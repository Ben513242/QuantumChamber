# M10 高階艙體（11×11×11 三層同心）

## 最新：M10 整合、證據夾刪除與工作樹退役（2026-12-16）

### 裁示原文

人工 smoke 結果 push（`84818a1`）之後，controller 以 AskUserQuestion 問三題，題目與選項由 controller 撰寫；三題使用者都選建議項。

1. 題目：「M10 人工 smoke 4 項都 PASS，結果已 push 在 84818a1；那筆的 push CI 還在跑，重型 CI 已在 feac07e 全綠，之後只改了文件。要把 main 從 799e169 快轉到 84818a1 嗎？」
   - 選：「CI 綠後快轉到 84818a1（建議）」——「等 84818a1 的 push CI windows-native 綠，在主 checkout 用 git merge --ff-only 把 main 從 799e169 前進到 84818a1（含 9×9×9 評估與 M10，共 21 筆），push main 後讀回確認。主 checkout 沒有未追蹤檔，不會被擋。之後記錄合併、tag、退役的整合狀態文件，也照 M9 的做法用 --ff-only 讓 main 跟上。」
   - 未選：「先不合併」——「main 保持 799e169，M10 留在分支上，之後再決定。」
2. 題目：「要為 M10 打 annotated tag m10 嗎？」
   - 選：「建立在 84818a1（建議）」——「main 快轉之後，在 84818a1（含 smoke 結果的那一筆）建立 annotated tag m10，push 並讀回，之後不移動。比照 M9 的 tag 指向結案文件那一筆。」
   - 未選：「先不打 tag」——「不建 tag，之後再決定。」
3. 題目：「兩個工作樹怎麼處理？M10 工作樹的 run/ 約 1.3 GB（smoke 測試世界與驗證執行目錄，測試世界在 repo 外的證據夾已有整份複本），.superpowers/ 約 4.5 GB（SDD 紀錄與驗證結果）；9×9×9 評估工作樹是乾淨的，它的分支內容已全部包含在 M10 分支裡。」
   - 選：「比照 M9 文字紀錄後刪除兩個（建議）」——「main 與 tag 處理完，先 push 一筆整合狀態文件（含 AGENTS 接手入口更新），再逐一核對路徑唯一、不是 reparse point、沒有 Java 在用、session.lock 已釋放，然後 git worktree remove 並 prune，不做外部備份。兩條分支在本機與 origin 保留；W10 producer 工作樹保留不動；repo 外的證據夾保留到你說可以刪。」
   - 未選：「只刪 9×9×9 評估工作樹」——「評估工作樹照上面的程序刪除；M10 工作樹（含 run/ 與 .superpowers/）先保留，之後再決定。」；「兩個都先保留」——「工作樹暫時不動，之後再決定。」

之後使用者另外打字指示（原文）：
- 「穿梭拓樸分析做成本地頁面放在docs/下 不要分享，repo 外的證據夾應該都可以刪除。然後繼續M10收尾」
- 「可以放在docs/ 下追蹤，我說的是不要發布成帳號的網頁」
- 問到 W10 producer 工作樹為什麼保留，controller 說明用途後，使用者回「保留，繼續M10收尾」。

controller 讀法（不是使用者裁示）：
- 「證據夾」指 `C:\Users\Ben\Documents\QC-acceptance-evidence` 底下依日期命名的 8 個資料夾。`tools`、`downloads`、試玩版 `QC-test-builds` 與使用者自己世界的備份 `QC-acceptance-backup-20260924` 不是證據夾，保留，並已告訴使用者。
- 第 3 題說明裡「測試世界在 repo 外的證據夾已有整份複本」，在證據夾刪除之後不再成立。M10 工作樹退役之後，smoke 測試世界 `QC-M10-SP-20261216` 就不再有任何複本。
- 這幾項授權都只用這一次，不外推為其他 main 前進、tag、刪除的授權（比照 M7～M9）。

### 執行

- 拓樸頁面：`docs/量子艙穿梭拓樸分析.html`。這是單一檔案、不載入外部資源的頁面，用瀏覽器直接開；內容是 2026-12-15 的分析，M10 段改寫成 smoke 驗到的現況。用無頭 Edge 看過寬版、390px 寬與深色模式。沒有發布成網頁。
- 證據夾（13:1x）：刪除前核對過，沒有 reparse point、沒有 Java，15 個 `session.lock` 都能獨占開啟。刪除 8 個資料夾，合計約 2.2 GB，讀回都不存在：
  - `2026-09-30`、`2026-10-01-f1b`；
  - `2026-11-12-m6`、`2026-12-04-m7`、`2026-12-09-m8`；
  - `2026-12-11-m9-textures`、`2026-12-12-m9`、`2026-12-16-m10`。
  
  各 milestone note 裡引用這些證據夾的路徑與 SHA-256 已經無法重驗，以文字紀錄取代。
- CI：`84818a1` 的 push CI 49722253242，`windows-native` 在 13:26 success；Ubuntu `build` 失敗，依規定不採計。
- main：13:26 在主 checkout 以 `git merge --ff-only` 從 `799e169` 前進到 `84818a1`，push 之後 `ls-remote` 讀回 `84818a1`，主 checkout porcelain 為空。
- tag：annotated `m10`，object `a42ac442d6c9f28031c9224da5280f794fe115cd`，peeled `84818a1`。13:27 push 並讀回，之後不移動。
- 這一筆（整合狀態文件）push 之後：
  - 等它的 `windows-native` 綠，main 再以 `--ff-only` 跟上；
  - 再退役兩個工作樹。
  
  結果由下一個任務開工時記錄。

## 接手入口（M10 開發期間）

- 開工：2026-12-15 15:1x。
  - 工作樹 `.worktrees/m10-advanced-chamber`，分支 `codex/m10-advanced-chamber`。
  - 從 `codex/9x9x9-eval` 的 `664fd60` 開出，所以評估報告與裁示都在這條分支上；合併 main 時一起快轉。
  - 開工時 main 是 `799e169`。
- 依據：
  - 評估報告 `docs/superpowers/specs/2026-12-15-9x9x9-evaluation.md`；
  - 9×9×9 note 的「報告裁示」節：開 M10、11×11×11 三層同心、投影只帶外裝甲、同意兩處存檔 schema 變更。
- spec v1.0 已採用（16:1x）：`docs/superpowers/specs/2026-12-15-m10-advanced-chamber-design.md`。使用者選了登記檔「只有高階艙才帶」，以及「照 v0.2 採用，寫 plan 並開始 P1」，原文在下方「spec 裁示」節。
- plan 已定稿：`docs/superpowers/plans/2026-12-15-m10-advanced-chamber.md`，經一席審查（C0／I7／M8），全數處理。
- 進度：P1（`06f26ad`）、P2（`0530c31`）、P3（`3032801`，CI 的 JAR 檢查因命名失敗，`2bc1a38` 已修）、P3a（`9f948eb`）、P4（`861c728`）、P5 已完成，見「交回紀錄」。P2 是第一段（不改存檔）的可停點。
- 之後完成的部分：CI 偶發修正（`bd94f4b`）、P6（`0dfb354`）、W10 PASS（`feac07e`）；勘誤 E-1、E-2 已經使用者同意，寫在 spec 第 18 節。
- 重型 CI run 49574226093（`feac07e`）的 Windows 各 job 全綠。人工 smoke 已在 2026-12-16 由 Claude 代操作，4 項都是 PASS，見文末「人工 smoke 結果」。
- 合併 main、打 tag、退役工作樹：使用者 2026-12-16 已同意，見最上方一節。
- `EnterWorktree` 對這個工作樹也會因主 checkout 的 dubious ownership 拒絕，用絕對路徑工作，不要繞過。

## 範圍裁示

### 評估報告的四題（2026-12-15 15:0x）

原文在 `docs/implementation-notes/2026-12-15-9x9x9-evaluation.md`「報告裁示」節，這裡不重錄。四題的結果：
1. 現在開 M10，排在 Linux 前；
2. 11×11×11 三層同心；
3. 投影只帶外裝甲；
4. 同意兩處 schema 變更（登記檔 v3 加 `Tier`，ledger 高階紀錄加尺寸鍵）。

### spec 層級的玩法題（2026-12-15 15:1x）

controller 依第 1 題所選說明「寫之前先問 spec 層級的玩法題」，以 AskUserQuestion 分兩輪問了七題。題目與選項由 controller 撰寫，七題都選建議項。題目與選項照錄如下。

**第一輪**

1. 外裝甲保護
   - 題目：「M10 高階艙（11×11×11：本體 7×7×7、外面第 1 圈紅石夾層、第 2 圈外裝甲）在原世界的外裝甲要不要保護？現在通電中的艙，本體 7×7×7 整個受保護（拆不掉、炸不掉）。如果把保護擴到整圈（含夾層），夾層的紅石會被凍住、可能斷不了電，所以夾層一定不保護。」
   - 使用者選：「通電時保護外裝甲（建議）」——「通電期間本體與外裝甲都拆不掉；夾層照常運作、可以關電。艙的等級在每次通電時判定；要升級或降級，先斷電、改外圈、再通電。」
   - 未選：「外裝甲不保護」——「和現在玩家自己包外層一樣，任何人都能拆、爆炸會炸到。等級改在每次出發時判定，並凍結到本趟結束；旅程中外裝甲被拆，本趟的投影照舊帶裝甲。」
2. 投影佔地
   - 題目：「高階艙第一次在某個平行宇宙出現時，要佔多大？現在 7×7×7 投影第一次出現時，範圍內原有的方塊與箱子會被覆寫（不掉落），範圍內的玩家會死（掉落物移進艙內），其他實體會被移除。」
   - 使用者選：「整個 11×11×11（建議）」——「本體與外裝甲照模板寫，夾層與門前通道清成空氣；覆寫、致死與清除的範圍照現行規則擴大到 11×11×11。之後再造訪只修本體與裝甲，夾層和艙內一樣不碰。衝突檢查也用 11×11×11：範圍內已有別座艙的投影（例如拆掉的舊艙留下的）時，照現行規則永久封鎖那個宇宙。」
   - 未選：「夾層保留原地形」——「只寫本體與外裝甲，夾層與門前通道保留目的地原本的方塊（可能是石頭、岩漿或水）；致死與清除仍要涵蓋外裝甲，範圍變成中空的形狀。投影看起來像裝甲包著一層地形，門口可能被石頭堵住。」
3. 舊投影
   - 題目：「一座艙在某個宇宙已經有 7×7×7 投影，之後原艙升級成高階再造訪那個宇宙，舊投影要不要升級？升級時，外圈那兩格範圍裡玩家在那個宇宙放的箱子會被覆寫（內容消失，和第一次出現的已知行為相同）。」
   - 使用者選：「已出現過的宇宙維持原尺寸（建議）」——「每個宇宙的投影大小在第一次出現時就定下來，之後不變；只有新宇宙才出現高階投影。不會吞物、規則簡單；代價是同一座艙在不同宇宙大小不一。」
   - 未選：「升級，外圈照第一次出現處理」——「再造訪時把外圈補上，外圈範圍照第一次出現的規則覆寫與清除（玩家在那裡放的箱子內容消失），本體照舊只修復。每個宇宙看起來一致，但多一條吞物路徑。」
4. 正面
   - 題目：「高階艙正面要怎麼開口？本體正面有 5×5 門、門上方的 Controller（要能點到）與門框燈條；外面還有 2 圈（夾層、外裝甲）擋在前面。Controller 的供電或比較器可放在它正上方或正前方那一格（都在夾層）。」
   - 使用者選：「正面整面讓開，本體凹進 2 格（建議）」——「外裝甲在正面只圍成一個 11×11 的外框，中間 7×7 不包。從前面看是一圈裝甲框，往內 2 格是本體正面，門、Controller、燈條都露出來。」
   - 未選：「只開門洞與 Controller 一格」——「外裝甲在正面除了 5×5 門洞與 Controller 前的 1 格之外都要包滿，看起來更厚實；本體正面的燈條會被擋住，Controller 要從 2 格深的小洞點。」

**第二輪**

5. 裝甲材質
   - 題目：「原世界的高階艙，外裝甲那一圈（第 2 圈）要用什麼方塊才算數？投影到平行宇宙時，裝甲一律照模板寫成模組合金，所以這題只影響原艙的判定，不會讓人在宇宙裡白拿方塊。現在本體的內壁可以用基岩或模組合金，登記後基岩會自動換成合金。」
   - 使用者選：「和內壁一樣：基岩或合金（建議）」——「規則一致：生存模式用合金蓋，創造模式也能用基岩；基岩照內壁現行的做法換成合金外觀。通電時兩種都受保護。」
   - 未選：「只認模組合金」——「外裝甲一定要是合金；用基岩蓋的外圈不算高階。」
6. 外觀
   - 題目：「高階艙的外裝甲要什麼外觀？另外，艙外的呼吸輝光粒子現在生在 7×7×7 四個角柱外側，包上兩圈之後會被擋在裡面看不到，所以輝光一定會移到 11×11×11 的外側。」
   - 使用者選：「素面合金，輝光移到外側（建議）」——「外裝甲全部是素面合金，不加新裝飾；本體的裝飾照舊（從正面凹口看得到）。不用畫新材質，M10 專心在判定與投影。」
   - 未選：
     - 「正面外框加燈條與角落燈點」——「外裝甲正面的 11×11 外框加上門框式的直燈條與角落燈點（和本體正面同一套做法）。要多一片任務、畫新材質，並在你看過截圖後定稿。」
     - 「每一面都加裝飾」——「外裝甲六面都套燈條、格柵等裝飾。工作量最大，也可以之後另開一片。」
7. 沿用現狀
   - 題目：「下列幾點我打算在 M10 spec 裡維持現狀，不另做高階版本：走廊入口艙維持 7×7×7（改大會讓舊存檔的走廊驗證失敗、開不起來）；艙內 5×5×5、門、燈號、能量柱、多人返還站位都不變；高階艙除了外裝甲與投影帶裝甲，沒有其他玩法差異。可以嗎？」
   - 使用者選：「照這樣維持現狀（建議）」——「M10 只做外圈的判定、保護、外觀與投影；其他行為和 7×7×7 艙完全相同。」
   - 未選：「高階艙要有其他玩法差異」——「例如更多人數、更快的準備或別的效果；選這項請在備註說明，我評估後再問細節。」

**controller 讀法**（不是使用者裁示）
- 這七題加上評估報告的四題，就是 M10 的範圍。spec 照這些寫，不擴大。
- 其他存檔欄位的增減、裁示沒提到的玩法規則、修改保護檔（`HomeClosure`、`HomeRootFence`、`HomeRootTickets`）、放寬測試時限、新增 CI 段，仍是紅線。
- 評估報告第 1 節列了保護檔「不用改」的五條前提，spec 要逐條守住。

### spec 裁示（2026-12-15 16:1x）

spec 草稿 v0.2 push（`4e0344e`）之後，controller 以 AskUserQuestion 一次問兩題，題目與選項由 controller 撰寫。兩題都選建議項，照錄如下。

1. 登記檔
   - 題目：「M10 spec 草稿已完成（commit 4e0344e），有一件存檔格式要你決定。你先前同意「艙的登記檔加一個尺寸等級欄位、版本從 2 升到 3」，當時的做法是每筆都加。寫 spec 時我想改成：只有高階艙那筆才帶這個欄位，世界裡有高階艙時才寫成版本 3，沒有就照寫版本 2。差別在沒蓋高階艙的世界還能不能用 M9 版開。要用哪一種？」
   - 使用者選：「只有高階艙才帶（建議）」——「沒蓋高階艙的世界，登記檔完全不變，仍可用 M9 版開；蓋了高階艙才升到版本 3。代價：讀檔多兩條檢查規則；最後一座高階艙拆掉或降級後，檔案會退回版本 2。和投影紀錄的做法一致。」
   - 未選：「每筆都帶，一律版本 3」——「形狀單純；但用 M10 存過的世界一律不能再用 M9 版開，即使沒有蓋任何高階艙。」
2. spec 採用
   - 題目：「M10 spec 草稿 v0.2 已經兩席審查加一輪窄審，沒有未解決的問題。裡面有幾個我自己定、你看得到後果的決定：外裝甲範圍撞到鄰艙時這次當成 7×7×7；等級改變時不加文字提示（外裝甲轉成合金、輝光移到外側就是回饋）；7×7×7 不能蓋進高階艙的夾層；原地重建接管舊外殼時沿用舊外殼的尺寸；多人遊戲時，有人拆了斷電原艙的外裝甲、另一人從投影艙出發，可能仍拿到高階尺寸（列為已知限制）。要照這版採用、接著寫實作計畫嗎？」
   - 使用者選：「照 v0.2 採用，寫 plan 並開始 P1（建議）」——「spec 定稿。寫 plan（切 P1～P6），一席審查後從 P1 開始實作：P1 是幾何與外裝甲判定，只加新類別與 JUnit。第一段 P1～P2 不改存檔、不碰投影。」
   - 未選：
     - 「採用，但先給我看 plan」——「寫好 plan 後停下來，等你看過再開始 P1。」
     - 「我想改某些決定」——「在備註寫要改哪一點，我改 spec 後再送審。」

controller 讀法：第 2 題授權寫 plan、一席審查後開始 P1。之後各片照 plan 與 AGENTS「驗證分級」推進；紅線照舊要先問。合併 main、打 tag、刪工作樹都不在這次授權內。

### 天然基岩層裁示（2026-12-15 17:3x）

P2 push（`0530c31`）之後，背景安全審查指出：外殼與外裝甲的轉換會把世界生成的基岩也轉成合金，而「OFF 且已核對」時生存玩家挖得動合金。controller 讀碼確認可行：`ChamberDetector` 只看外殼格，`SurvivalMining.permits` 在 OFF 時允許挖合金。controller 在回報文字裡提出的建議原文如下（不是 AskUserQuestion）：
- 「兩種轉換都跳過基岩層的高度，也就是各維度最底下 5 層，加上地獄頂 y=123～127。這些格子維持基岩，外觀上不會變成合金，但艙照樣成立、照樣能用。」
- 「要照建議修（併進 M10，連 M9 的內壁一起修），還是當作已知限制保留，回我一句就好。」

使用者回覆原文：「照建議修，連 M9 內壁一起」

controller 讀法（不是使用者裁示）：
- 範圍：
  - M9 的內壁轉換（`ShellTargets.convert`）與 M10 的外裝甲轉換（`ArmorConversion`）都跳過兩種格：所在世界最底下 5 層（`bottomY`～`bottomY+4`，每個維度都算），以及地獄維度的 y=123～127。
  - 這些格維持基岩。`validate` 與外裝甲判定都不變，基岩照樣算數。
- 不做：
  - 已經轉成合金的格不轉回去，因為分不出原本是不是天然基岩。
  - 終界的出口傳送門、折躍門、黑曜石柱頂的基岩不在建議範圍內，列為已知限制。
  - 投影在平行宇宙，生存玩家挖不動（`SurvivalMining` 定義第 3 點），所以投影寫入器不改。投影的外觀維護共用 `ShellTargets.convert`，跟著跳過（P3a 審查 M-1 澄清）。
- 做法：等 P3 commit 之後另開一片「P3a 基岩層」，一席審查。
  - P2 的高階 GameTest fixture 外裝甲底面在 y=−60，正好落在主世界底下 5 層（P2 的 GameTest log：Controller 在 y=−52，Controller 的 local y 是 6，外裝甲底面的 local y 是 −2）。所以高階錨點改成「7 的錨點＋(0,2,0)」，外框範圍變成 y 1..11，仍塞得進 `m1_empty`（這是 plan P-3 的技術調整）。
  - 另外加一個專門的案例，固定「底層基岩不轉」。
- 這次授權只用在這件事，不外推到其他玩法規則。

### CI 偶發裁示（2026-12-15 21:0x）

P4（`861c728`）的 push CI run 49531353874 中，`windows-native` 的 M5 GameTest 有 5 案失敗，都是「有界等待約 400 tick 逾時，紀錄停在 COLLAPSING」：
- `m5_universe_m9_no_wait_prompt_while_ready_paused`
- `prepare_seals_a_conflict_when_another_chamber_completed_an_overlapping_projection`
- `checkpoint_waits_for_a_clean_recheck_while_the_invariant_cells_keep_changing`
- `prepare_new_runs_the_destination_side_then_opens_the_passage`
- `prepare_rejected_seal_write_hands_the_door_back_open_until_the_retry_seals_it`

controller 的判斷是既有測試的偶發，不是 M10 回歸，依據如下：
- 這一步花了 804 秒，同分支前幾次約 590 秒；
- log 裡沒有任何 P4 新程式丟出的例外；
- 同一份程式碼在本機跑過三次 M5，都全過。

controller 以 AskUserQuestion 問處理方式，題目與選項由 controller 撰寫。使用者選了「另開一片修根因（建議）」，該選項的說明原文是：「P5、P6 照常推進。在合併 main 之前另開一片：讓「等待目的端載入」的期間不加速 tick，各案的 tick 上限不改。如果查完發現修法需要放寬任何時限，我會再問你。」

未選的選項：
- 「直接放寬這 5 案的等待」——「把這 5 案約 400 tick 的有界等待放寬（例如到 1200 tick）。最快，但屬於放寬時限，也可能蓋掉真的變慢的回歸。」
- 「先觀察，不處理」——「只記在 note，看之後的 push 與合併前的重型 CI 會不會再發生，再決定。合併前如果又紅，一樣要處理。」

controller 讀法（不是使用者裁示）：
- 「修根因、不放寬時限」是這次授權的界線。
- P5 技術席指出，`M5GameTestSupport.generatePreload` 正是過去為同類偶發加的修法（run 48760637330、48930781127）：先同步產生預載範圍，有界等待就不再包含非同步產生地形的時間。這和「等待期間不加速」是同一個目的，而且不改任何時限，所以優先採用。
- 修法只要涉及放寬任何時限，就再問使用者。

### 勘誤與人工 smoke 裁示（提問 2026-12-15 23:2x，使用者 2026-12-16 早上回覆）

P6 push（`0dfb354`）、W10 通過、重型 CI run 49574226093 觸發之後，controller 以 AskUserQuestion 一次問了三題，題目與選項都由 controller 撰寫。三題使用者都選建議項，原文照錄如下：

1. **勘誤 E-1**（spec 第 13 節「M5 §6.5」的改讀與 7.2 字面衝突）
   - 選：「spec 文末加勘誤（建議）」——「比照 M9：正文不動，在 spec 文末加一節勘誤，說明第 13 節那句只適用於「重新請求等待中紀錄」，「等待中改成完成、尺寸不同」照 7.2 算損壞。程式不改。」
   - 未選：「改成照第 13 節字面」、「只記在 note」。
2. **勘誤 E-2**（V11「record 已移除時用 7」從 M5 層改放到 M7 ExploreTrip）
   - 選：「spec 文末加勘誤（建議）」——「正文不動，在 spec 文末勘誤記下：V11 這一點改在 M7 ExploreTrip 段驗，理由是 M5 層走不到。不加測試。」
   - 未選：「仍要在 M5 層補一案」、「只記在 note」。
3. **人工 smoke**
   - 選：「合併前由 Claude 代操作（建議）」——「重型 CI 全綠後，比照 M9 在 repo 外的測試世界代操作 4 項（鍵鼠自動輸入＋截圖），不碰你的世界與受保護世界；結果記進 note 再問你合併。」
   - 未選：「你自己玩」、「先不做，直接考慮合併」。

controller 讀法（不是使用者裁示）：
- 第 3 題授權的範圍是：重型 CI 全綠之後，在 repo 外的測試世界代操作 spec 10.2 的 4 項。
- 不碰使用者的世界與受保護世界（`新的世界test (1)`、`m1-smoke`，以及主 checkout `run/client-base/saves` 的「量子盒」「新的世界」）。
- 合併 main、打 tag、退役工作樹仍要另外問。

**smoke 開始時間**：重型 CI 全綠之後（2026-12-16 07:4x），controller 問什麼時候開始代操作。題目說明「代操作會在 repo 外新建測試世界，用鍵盤滑鼠自動輸入開遊戲、截圖，預計 1～2 小時；這段期間不能碰滑鼠鍵盤，也不要用遠端桌面連進來」。使用者選「等我說可以」——「我先把其他事（push 文件、更新記憶）做完就停下來等，你之後說「可以開始 smoke」再開始。」

**違規紀錄（controller）**：記錄上述裁示的 commit `5c212b5` 在 2026-12-16 07:29 push，落在避開時段 06:45～08:00 內，也觸發了 push CI。原因是使用者隔天早上才回覆，controller push 前沒有核對時間。已 push 的不能收回，也不 force push，所以照實記錄並向使用者說明。之後每次 push 或觸發 CI 之前都先核時間。修正裁示時間的這一筆，在 08:00 之後才 push。

## 寫 spec 的輸入（controller 整理，spec 起草時再逐條讀碼確認）

**幾何**：以本體的 local 座標為準。
- 夾層是距本體 1 格的那一圈（local −1 與 7），外裝甲是距 2 格的那一圈（local −2 與 8）。
- 正面（z=−1、−2）在 x、y 屬於 0..6 的範圍不包；外裝甲的正面是一個 11×11 的外框。
- 夾層任何時候都不判定。外裝甲每格必須是基岩或合金，和內壁同一個 `ChamberCell` 分類。

**判定與等級**
- `ChamberDetector.validate` 的語意不動，它是保護檔 `HomeClosure` 的前提。
- 外裝甲另寫一個小類別判定，結果是 tier。
- 每次通電（含第一次登記）時判定，寫進登記檔的 `Tier`。

**原艙保護**
- 登記範圍改用 tier 尺寸，但夾層格放行（依幾何判斷，不讀世界）。
- 外裝甲在「OFF 且已核對」之外都拒絕未授權的寫入，和本體相同。
- 重疊檢查改用 tier 尺寸。

**投影**
- 新宇宙出發時，取登記檔的 `Tier`，在 PENDING 時寫進 ledger 的尺寸鍵，之後不變。
- 已有 entry 的宇宙照 entry 的尺寸修復，沒有尺寸鍵的舊 entry 就是 7×7×7。
- FIRST_WRITE：本體、外裝甲照模板寫（外裝甲是合金），夾層與門前通道清成空氣。
- 致死、清除、覆寫、衝突檢查與 volumeChunks 都用 tier 尺寸。
- REPAIR：只修本體與外裝甲；夾層和艙內一樣不碰，也不列為不變量格。
- `HomeEndpointAuthority` 的 expected `Entry` 要帶尺寸。
- 投影保護索引：外裝甲列為不變量格。

**外觀**
- 外裝甲是素面合金，基岩外裝甲照內壁現行的條件轉成合金。
- 呼吸輝光改依 tier 尺寸的外側。
- 本體裝飾、燈號、能量柱不變。

**不變的部分**
- 走廊入口艙 7×7×7、艙內 5×5×5、門、多人返還站位、chunk 票範圍（現有預載範圍已涵蓋 ±2）。

**分兩段**
- 第一段：判定、外觀、輝光，不改存檔、不碰投影。tier 即時推導，只用在外觀。
- 第二段：
  - 登記檔 v3 的 `Tier`、原艙保護與重疊；
  - 投影與 ledger 的尺寸鍵；
  - 跨重啟鏈；
  - 文件與人工驗收。
- 第二段的存檔與投影是高風險片：兩席審查、邊界測試，只對壞檔、吞物、死鎖做少量定向負控；存檔格式有改，所以要跑 W10。

**測試**
- 新 GameTest 依 batchId 前綴自動進 default 或 M5 run，不新增 CI 段。
- 11×11×11 在現行錨點下會掉出 `m1_empty` 模板底部，要改錨點或另開模板（只在 testmod）。
- 跨重啟鏈比照 M9 另立的表，不動 `M5CollapseRecoveryProbe.PHASES` 與 W10。

## 交回紀錄

**spec 草稿（2026-12-15 15:2x～16:0x）**
- 事實蒐集：三個唯讀子代理，分別查原艙端、投影的寫入、ledger 與恢復、投影的到達、衝突與索引。controller 抽查了關鍵行：登記檔版本與 `PowerState` 讀取、`findAt`、ledger 常數、`DestinationPreparer` 流程、保護索引，以及 T4 的 `registryBytesFromCrash`。
- 審查：
  - v0.1 兩席審查：規格席 C0／I6／M8，技術席 C0／I4／M7。
  - v0.2 窄審：10 項 Important 都修好，另找到 N-I1（等級判定漏了 RETURNING 轉通電，`ChamberPowerCoordinator.java:365-386`）與 5 項 Minor，已修。
- controller 讀碼更正了兩處：
  - D-7 原本以「T4 位元組比對」當理由，但那個比對是同一次執行的前後比較，不能當理由；
  - V14 的 `EntryStatus` 值是 `VALID`。
- 沒有跑任何測試，只改文件。待使用者裁示：spec 第 16 節（登記檔形狀），以及是否採用。（16:1x 已裁示，見「spec 裁示」節。）

**P1 幾何與外裝甲判定（2026-12-15 16:3x）**
- 改動：新增 `ChamberTier`、`ChamberTierGeometry`、`ArmorJudgment`（讀 `BlockState`，見 plan 明列的偏離），以及 JUnit `ChamberTierGeometryTest`、`ArmorJudgmentTest` 與測試用的 `AdvancedChamberLayout`（手寫預期值）。沒有改既有檔。
- 驗證：Tier 1 `gradlew test` exit 0，tests=1490、failures 0、errors 0、skipped 2（平台略過），基線 1480。
- 審查：一席 C0／I0／M5。controller 修了 M1（一半斷言永遠為真）、M2（加反向案例，守住「不成立時也回報基岩」）、M5（反例加門板、英文註解改中文），之後重跑 Tier 1 全綠。
- 遺留：
  - M3（`armorCells` 每次重算）在 P2 處理；
  - M4（tier 7 對照的是 `onShell` 的複本）在 P5 加對照測試。

**P2 即時等級、外裝甲轉換與輝光（2026-12-15 17:0x）**
- 改動：
  - 新增 `ChamberLiveTier`（記憶體、停服清空）、`ArmorConversion`；
  - `ChamberPowerCoordinator` 在外殼轉換之前判定即時等級，在之後做外裝甲轉換（沿用外殼轉換的條件）；
  - 輝光改用 `ChamberTierGeometry.bounds`，層數依高度計算；`armorCells` 改成預先算好（P1 M3）；
  - testmod builder 新增高階 overload（7×7×7 的部分沒改），以及 `M10ChamberGameTests` 5 案。
- 驗證：Tier 1 `gradlew test` tests=1493、failures 0、errors 0、skipped 2；GameTest default 204 案 0 失敗，root `gate-m10-p2-33212d6623d14e41aac5e9f06a87b451`。審查後只改了一句 javadoc，沒有重跑。
- 審查：一席 C0／I0／M6。controller 抽查了即時等級的位置（:150-154）與 `shellConverts` 旗標（:167）。M-2 補了 javadoc（observer 案例只涵蓋形狀更新），M-4（不提前結束）照 spec 3.2 接受。
- 遺留：
  - M-1：鄰艙本體與本艙只隔 1 格時，外裝甲轉換會改寫鄰艙的外殼，只影響外觀。P3 的重疊檢查會消除這個情況。
  - M-3：外裝甲轉換條件裡的 `!shellConverts[0]` 沒有負向案例，在 P3 改寫這段條件時補上。
  - M-5：builder 的 `ADVANCED_POWER` 與 `ADVANCED_CONTROLLER` 只適用 NORTH，P3 或 P5 要用其他朝向時改成依 frame 計算。
  - M-6：停在 P2 時，轉好的合金外裝甲在通電時也挖得下（保護在 P3）。
- push CI：`0530c31` 的 run 49504692059，`windows-native` success。

**P3 登記等級、schema 3、原艙保護（2026-12-15 18:1x）**
- 改動：
  - `ChamberRecord.tier`，9、8 參數建構子保留；
  - `ChamberRegistry`：帶 tier 的 `registerOrigin`、`setTier`；重疊用各自的外框範圍；`findAt` 改成擁有格；
  - 新增 `ChamberTierJudgment`：純函式，`Probe` 用注入的；
  - `ChamberRegistryState` 改 schema 3；輝光改讀登記等級；刪除 `ChamberLiveTier`；
  - 測試：JUnit `M10RegistrySchemaTest`、`M10ChamberTierJudgmentTest`，GameTest 新增 3 案。
- 驗證：
  - 實作者跑的 Tier 1：JUnit 1511；default 207 案（root `gate-m10-p3b-9649920662a04e3d80b9701d8208f9d3`）；M5 104 案（`gate-m10-p3-m5-37a39bc5017d4c7f948cb5f4099d4bb5`）；M7 `Main` 36 案（`m7-m10-p3-main-c14ea78db1e1403381674b9b827a3a97`）；全部 0 失敗。
  - 審查修正後 controller 重跑 JUnit 1511，0 失敗。修正後的 default GameTest 交給 push CI。
- 審查：規格席 C0／I1／M3，技術席 C0／I0／M5。
  - 已修：
    - 規格席 I-1：JUnit 補上本體 chunk 以外的外裝甲格，驗擁有格與保護；
    - 兩席的 M-1：降級被既有的重疊擋下時記 WARN；
    - 技術席 M-3：`setTier` 先建好新紀錄，再動索引；
    - 規格席 M-2：改正 GameTest 的註解。
  - P2 的遺留 M-1、M-3、M-5 都在這片處理了。
- 遺留與已知行為：
  - 紀錄是 RETURNING、而且有電時（例如 BUSY 或返還一直失敗），每次刷新都重判。這是 spec 3.3 的字面，但和 3.4「通電中補外裝甲仍是 7」的白話說明不同：旅程中補齊外裝甲，會在 20 tick 內升成 11。
  - 登記檔本來就重疊時（手改或損壞），降級會被擋下，紀錄留在 11、記 WARN。
  - 沒有測試的部分：`setTier` 漏了移除只會留下無害的殘影；從門前通道 (3,6,−1) 斷電；RETURNING 接上電的 GameTest。
- push CI：`3032801` 的 run 49517251045 中，`windows-native` 在「確認正式 JAR 不含測試碼」這一步失敗。訊息是 `M6_TESTMOD_LEAK`，entries 為 `ChamberTierJudgment$Probe.class`。
  - 原因：`m6-ci-gametest.ps1:65` 會擋下 JAR 裡名稱含「probe」的檔案（`ModPresenceProbe` 除外）。這是命名撞到規則，不是測試碼外洩。
  - 同一個 job 裡，前面的建置與 default、M4、M5、M6 GameTest 等步驟都是 success。
  - 修正：介面改名為 `ChamberTierJudgment.WorldFacts`，方法改名為 `tierFacts`，腳本不改。本機 `gradlew build` 通過（JUnit 1514），同一支 `-VerifyOnly` 對正式 JAR 與 sources JAR 都是 PASS。
  - 之後的實作：正式程式碼的類別名稱不要含「Probe」。

**P3a 天然基岩層（2026-12-15 18:5x）**
- 改動：
  - 新增 `NaturalBedrockLayers`：判定 `bottomY`～`bottomY+4`，以及地獄的 123～127；
  - `ShellTargets.convert` 與 `ArmorConversion.convert` 跳過這些高度上的基岩；已經是合金的格照常修正狀態（controller 決定，理由見 spec 第 17 節）；
  - testmod 的高階錨點改成「＋(0,2,0)」，並新增低錨點的建法；
  - spec 升到 v1.1（第 17 節等），plan 新增 P3a 節。
- 驗證：
  - 實作者：Tier 1 JUnit 1514；default 209 案（root `gate-m10-p3a-7986c22ccf844d9aace7222c5a7119a9`）；M5 104 案（`gate-m10-p3a-m5-f2abd146fa5c4c6a98f369891bff7e7d`）；全部 0 失敗。
  - 依 log 推算，模板原點確實在 y=−60。
  - 實作者查過既有的 fixture 與 probe，沒有外殼格落在底下 5 層；M7 段沒有跑。
- 審查：一席 C0／I0／M4，都是文件措辭，已改 spec 的 1.2、第 15 節第 9 條、第 17 節、第 14 節與 note。
- 遺留：
  - `contains(World, BlockPos)` 的地獄判定只有一行，沒有測試（審查 M-4，接受）；
  - 終界結構與已轉好的合金照舊（已知限制）。
- push CI：`9f948eb` 的 run 49523836665，`windows-native` success（同一次 push 也包含 `2bc1a38` 的改名修正，JAR 檢查通過）。

**P4 ledger schema 3、寫入契約、接管、HOME 端點（2026-12-15 19:3x）**
- 改動：
  - `ProjectionLedger.Entry.tier`，6、7 參數建構子保留；schema 3；`with` 不准改尺寸；`takeover` 沿用被接管者的尺寸；新增 `takeoverTierMismatch`；
  - `CollapseAuthorities.writeProjection`：PENDING→COMPLETE 尺寸不同時回 CORRUPT；WRITTEN 回傳 ledger 實際寫入的那一筆；
  - `writeTakeover` 先做前置判斷；
  - `HomeEndpointAuthority` 改成兩段比對；
  - `ProjectionProtectionIndex.confirmed` 遇到尺寸不同就丟 IAE；
  - JUnit `M10ProjectionLedgerTierTest`。
- 驗證：
  - 實作者：`build`（JUnit 1523）與 JAR 檢查都 PASS；M5 104 案（root `gate-m10-p4-m5-0ec92e5483834e2da8cfcf4a2a895f40`）；M7 `Select` 28 案（`m7-m10-p4-select-233c3d829e084687bc9cf240a10f6ff9`）；default 209 案（`gate-m10-p4-7d6eba8d682447079fd6ad7a310403f9`）；`Entry` 15 案（`m7-m10-p4-entry-493c8b53fe494ca0a05c585bf54a5bf2`）；全部 0 失敗。
  - controller 改完審查項之後，重跑 `build`（JUnit 1523）與 JAR 檢查，都 PASS。
- 審查：規格席 C0／I0／M3，技術席 C0／I0／M6。已修：
  - `UNCHANGED` 的 javadoc；
  - `takeoverTierMismatch` 遇到空清單時改丟 IAE；
  - 寫明接管與 decode 的耦合，並補一行往返斷言；
  - 「放在最後」的註解（1.21 的 NbtCompound 是 HashMap，鍵的位置不由 put 順序決定）。
- controller 的決定（不是使用者裁示）：請求 COMPLETE、既有 COMPLETE 而尺寸不同時，沿用 UNCHANGED、帶回既有那筆；既有 entry 優先，這種情況正常流程走不到。接管時本艙已是 COMPLETE 不比尺寸（plan M-6）。
- 待勘誤（收尾時問使用者）E-1：spec 第 13 節「M5 §6.5」的改讀「既有 entry 的尺寸和本次請求不同時以 entry 為準，不算 `AUTHORITY_CORRUPT`」，字面上和 7.2「請求 COMPLETE、既有 PENDING 而尺寸不同回 CORRUPT」衝突。實作照 7.2 與 V08 做，第 13 節應限定在「請求 PENDING」。
- 遺留：
  - 給 P5：V14 必須明確斷言 tier 11 的投影經 `inspectEntry` 得到 VALID，而且能走走廊回家。目前把 `inspectEntry` 改回舊的 `expected::equals`，所有測試都還是會過（技術席 M-5）。
  - HOME 比對第二段沒有反向測試（規格席 M-2，`confirmed` 已擋下前提，接受）。
- push CI：`861c728` 的 run 49531353874 中，`windows-native` 的 M5 GameTest 有 5 案逾時失敗。判斷是既有偶發，處理方式見「CI 偶發裁示」節。同一個 job 裡其他步驟（建置、default、M4、M6、Main-only、JAR 檢查）都是 success。

**P5 投影寫入、尺寸來源、到達、衝突、保護索引（2026-12-15 21:5x）**
- 時限估算：依據 main CI 49473351771 的實測時間。
  - ExploreTrip：改動前 251 秒，估計約 281 秒；
  - EntryTrip：改動前 217 秒，估計約 238 秒；
  - M5：改動前 475 秒，估計約 485 秒。
  
  三項都遠低於回報線。README:1169「ExploreTrip 接近 450 秒」已過時，P6 一併修正。
- 改動：
  - `ProjectionWriter` 新增 4 參數 `write`：FIRST_WRITE 寫 1331 格、REPAIR 寫 771 格，`loaded` 與擋人範圍都改用外框範圍；
  - 新增 `ProjectionTierSource`：依序取既有 entry、登記 record、7，最後做高度防禦；
  - `DestinationPreparer`：在接管之後、衝突之前決定尺寸，之後一律用 entry 的尺寸；
  - `ProjectionArrival` 改用外框範圍；`ProjectionProtectionIndex` 改用外框範圍與 `invariant`；
  - 兩個 writer mixin 改掛 4 參數 `write`；
  - 新增 M5 的 `M10UniverseGameTests`（6 案）、ExploreTrip 3 案、EntryTrip 2 案、JUnit `M10ProjectionTierTest`；
  - `gates.ps1` 的 `$M5RunClasses` 與 `m7-inventory.json` 跟著更新。
- 驗證：
  - 實作者：
    - `build`（JUnit 1531）與 JAR 檢查都 PASS；
    - M5 110 案（root `gate-m10-p5-final-m5-2698773d10f241d0b13d1df62d216762`）；
    - default 209 案（`gate-m10-p5-final-40c4c3604e9949a9a30e656c55142014`）；
    - ExploreTrip 14 案（`m7-m10-p5b-exploretrip-8573b46820d84daa81f74298ded77f67`）；
    - EntryTrip 17 案（`m7-m10-p5d-entrytrip-a68e2d72bc624707b3b91ff538ec4b00`）；
    - probe `w4,w6x` PASS，兩個窗口都打得到；
    - 以上全部 0 失敗。
  - M7 段中途有三次紅燈，都是新 fixture 的問題：同一個 tick 才蓋好就操作、在 A 艙內就供電。修好後換新 root 重跑。規格席抽查過失敗的 root，確認原因在測試，不在正式程式碼。
  - 審查修正之後重跑：`build`（JUnit 1531）、JAR 檢查、M5 110 案（`gate-m10-p5-fix-m5-b4d50c33fef0429b8e6f70655bb7b1b2`），都 0 失敗。修正只改了 M5 類別、註解與說明，所以 default 與 M7 段沒有重跑。
- 審查：規格席 C0／I0／M6，技術席 C0／I1／M5。
  - 技術席 I-1：新案例 V09、V12 改用 `generatePreload`，和 CI 偶發同一類的風險；
  - V13 的破壞斷言改用創造模式玩家；
  - V09 補上「移除的實體＝1」與 checkpoint chunk 探針；
  - 改正 `M5GameTestSupport` 的註解與 `ProjectionWriter` 的類別說明。
- controller 接受的實作者決定：
  - (b) 高度防禦只用在從登記 record 取尺寸的時候；
  - (c) V13 的流體斷言改成「未授權寫成水回 false」；
  - (d) `DormantOrigin.whenRegistered` 改讀 `power` 欄位，7×7×7 的行為不變。
- 待勘誤（收尾時問使用者）E-2：spec 10.1 V11「record 已移除時用 7」標在 M5 層，但從原艙出發走不到這種情況（`CollapseService.java:1105-1109` 要求紀錄存在）。改放到 M7 ExploreTrip 的 `m7_home_m10_removed_root_trip_windows`，情境是從投影艙出發、原艙紀錄消失；斷言內容不變，JUnit 另外測規則本身。
- 遺留：
  - spec 6.1「record 已 destroyed 也用它的 Tier」沒有測試。`RootFaults.destroyRecord` 用 9 參數建構子，會把 tier 掉回 7，不能直接拿來測。
  - V09 的 checkpoint chunk 斷言這次 `outerChunks` 等於 `bodyChunks`，分不出 7 與 11；跨 chunk 的情況由 JUnit 涵蓋。
  - 給 P6：README 的「M5 run 四個 class」要改成五個；`m5_universe_prepare_degraded` 是唯一案例的說法也要改。

**CI 偶發修正（2026-12-15 22:3x，依「CI 偶發裁示」）**
- 根因（CI 49531353874 的 log）：
  - 新宇宙的預載要等非同步產生地形。這次慢的 runner 上，事先沒有同步產生的 26 筆等了 302～477 tick；main CI 49473351771 最多只有 214 tick。
  - 有約 400 tick 有界等待的案例，把這段時間算了進去。
  - 有用 `generatePreload` 或 `forceProjectionChunks` 的案例，預載都是 0 tick。
- 改動：只動 testmod，純新增：
  - 在 4 個 M5 類別的 35 處，於等待開始前呼叫既有的 `M5GameTestSupport.generatePreload`；
  - 要驗非同步預載行為的案例延後才呼叫，例如 `prepare_new`、`prepare_power`、`wait_loading`、兩個 `old_timeout` 案。
  - `tickLimit`、有界等待的 tick 數、`PREPARE_WAIT_TICKS` 都沒改，`src/main` 也沒改。
- 驗證：
  - 實作者：`build`（JUnit 1531）、M5 110 案（root `gate-m10-flake-m5-fbbb00e79364484ba33b6f88ea4bcfbf`），0 失敗；在 RESOLVE 就產生的案例，預載都是等了 0 tick。
  - 審查修正之後，controller 重跑 M5 110 案（`gate-m10-flake2-m5-5fb08ebb21b34201ac8f706ee0cfc435`），0 失敗。
  - 慢的 runner 本機重現不了，偶發是否消失，以之後的 push CI 為準。
- 審查：一席 C0／I1／M2。
  - I-1：`prepare_power` 的產生點早了 1 tick，會讓 `sealedAgainAfterTheEdge` 偶發失敗。已改到記下該 witness 之後才產生。
  - Minor：`everyPreloadChunkFull` 補註解；`passageToUniverse` 的 javadoc 補一句。
- controller 的決定：
  - M7 段的同類案例不改：`formal_projection_trip_uses_real_controls` 與 `passage_participant_close_requires_player_reclose_windows` 的上限是 1200 tick，原生探針列是 1200～2400 tick，至少是觀測最差值 477 tick 的 2.5 倍。之後如果真的逾時，用同樣的 `generatePreload` 修，不放寬時限。
  - `prepare400Snapshot` 診斷保留。
- push CI：`cedb461` 的 run 49554997835 中，`windows-native` 的 M5 步驟（110 案）是 success。

**P6 跨重啟鏈、README（2026-12-15 23:1x）**
- 改動：
  - 新跨重啟鏈 `advanced`（1 條、2 phase，testmod `M10AdvancedRecoveryProbe`／`M10AdvancedRecoveryChain`，比照 M9 另立的表）：高階 FIRST_WRITE 寫到一半（`PROJECTION_CELL_WRITTEN`，實測第 540 格）時當機，重啟後照 11 重做；
  - halt 前在 U 的夾層與門前通道放金磚，用來分辨照 7 重做與照 11 重做；
  - `M5CollapseFixture` 加 `beforePower` 參數，舊呼叫不變（controller 接受這個和 plan 字面的偏離）；
  - `build.gradle` 加 run `m10Advanced`；
  - `m5-collapse-probe.ps1`、`cross-restart-check.ps1`、`build.yml` 的 `-Only` 與 artifact 都已同步（不是新 CI 段，timeout 不變）；
  - 根目錄 README 加「M10 高階艙體」節；驗證 README 與 AGENTS 同步改。
- 驗證：
  - `build`：JUnit 1531，JAR 檢查 PASS；
  - `-Only advanced` PASS，51 個具名斷言都成立（`collapse-run-d5cdb57cb5ed49789da0dbb463fb2a54.json`）；
  - `-Only w4,takeover` 回歸 PASS（`collapse-run-b2905886fb4f4f9cbb0953427413c818.json`）；
  - W10 要求工作樹乾淨，commit 之後才跑，結果見下一筆。
- 審查：一席 C0／I0／M6。已修：README 門前通道的說法前後矛盾、README 9×9×9 那一條補限定條件、AGENTS 與驗證 README 補 `advanced`、鏈的說明。人工 smoke 說明放在下面。
- 遺留：README 沒寫 spec 第 15 節第 6 點（原地重建沿用舊外殼的尺寸），細節在 spec。
- W10（23:2x，在乾淨的工作樹上跑，HEAD `0dfb354`）：`m5-collapse-probe.ps1 -Only w10` exit 0。
  - `w10-restart` PASS（ending=stop、javaExit=0）；
  - summary：`.superpowers/verification/collapse-run-dc6197ec7371440ab0e7f2fc268f3c5d.json`；
  - bridge-import SHA-256 `2998DEA5C281676EDDC675148C6CDE492AAFAE857E97775C509885DBA1277774`。

**CI 讀回（2026-12-16 07:3x）**
- 重型 CI run 49574226093（workflow_dispatch，`feac07e`）的 Windows 各 job 都是 success：
  - `windows-native`（M5 步驟 713 秒）；
  - `m6-native`；
  - `cross-restart-native`（含新鏈 `advanced`）；
  - `m7-validation`（Windows）；
  - `m7-home-native` 六組與 aggregate。
  
  Ubuntu 的 `build` 失敗依規定不採計。
- push CI 的 `windows-native` 都是 success：
  - `cedb461` 49554997835（M5 613 秒）；
  - `bd94f4b` 49565901276（M5 745 秒）；
  - `0dfb354` 49573897900（M5 588 秒）；
  - `feac07e` 49574224383（M5 514 秒）。
  
  `bd94f4b` 那次 runner 和失敗那次（804 秒）一樣慢，110 案全過，是偶發修正有效的正面證據。

**人工 smoke 說明（spec 10.2；2026-12-16 已由 Claude 代操作，結果見文末「人工 smoke 結果」）**
- 共通準備：
  - 用世界複本或全新的生存世界；
  - 艙蓋在主世界地表附近，不要靠近世界最底下 5 層；
  - 材料可以用指令補，基岩用指令或創造模式取得。
1. 蓋一座高階艙並通電，看外裝甲換成合金、輝光移到外側。
   - 做法：
     - 照平常蓋一座 7×7×7 艙；
     - 外面空出 1 格夾層，再包一圈 1 格厚的外裝甲，共 553 塊，大部分用合金，側面與頂上混幾塊基岩；
     - 艙門那一面，本體正前方 7×7 往外兩格空著；
     - 控制器正上方那一格（在夾層裡）放一支拉桿，夾層裡接一條紅石線到拉桿旁；
     - 外裝甲全部蓋好才扳下拉桿通電。
   - 預期：
     - 約 1 秒內，外裝甲裡的基岩都變成沒有裝飾的合金，原本的合金不變；
     - 呼吸輝光出現在 11×11×11 的四個角外側、從底到頂；
     - 夾層的紅石線只跟著拉桿亮滅；
     - 用鐵鎬挖外裝甲挖不動，畫面出現「這座艙還有電、正在使用中，或還在核對狀態；斷電並等旅程結束後才挖得動。」；
     - 夾層裡的方塊照常挖得動。
2. 出發到新的宇宙，看投影有外裝甲、夾層是空的、門前兩格走得出去。
   - 做法：
     - 全員帶著量子態藥效進入本體，關門出發；
     - 在走廊選一扇通往新宇宙的一般門；
     - 門口變成可以穿過的量子膜之後，穿過去。
   - 預期：
     - 投影艙是 11×11×11，最外一圈是沒有裝飾的合金；
     - 夾層是空的，原艙的拉桿與紅石線沒有跟過來，原地的地形被清掉；
     - 艙門往外兩格是空的，走得出外框；
     - 挖投影的外裝甲挖不動，畫面出現「投影艙與走廊的方塊挖不動。」。
3. 回到原艙，用夾層的拉桿斷電，再拆外裝甲。
   - 做法：
     - 點回家門回到原艙，走到艙外，扳起夾層的拉桿斷電；
     - 等約 1 秒，挖一格外裝甲；
     - 放回去、通電，再試挖一次；
     - 最後斷電、挖掉一個角的外裝甲，再通電。
   - 預期：
     - 斷電後控制器熄燈，約 1 秒後外裝甲挖得動，掉回合金；
     - 放回去再通電之後又挖不動；
     - 缺一格外裝甲時通電，變回一般的 7×7×7：輝光回到 7×7×7 的角上，外裝甲通電時也挖得動，沒有文字提示。
4. 不蓋外裝甲的 7×7×7 艙照常出發與回家。
   - 做法：在高階艙 11×11×11 範圍以外的地方，另蓋一座沒有外裝甲的 7×7×7 艙；通電、出發到新的宇宙，再點回家門回來。
   - 預期：和 M9 相同。投影只有 7×7×7，旁邊的地形保留；輝光在 7×7×7 的角上；回到原艙穿膜時的同一個 XYZ 與朝向，畫面顯示「已回到原本世界。」（README「M7 正規回程」第 6 點）。
   - 更正（2026-12-16，controller）：這一點原本寫「回到原艙時人在艙內」，是撰寫錯誤；回程落點是穿膜時的位置，不保證在艙內。smoke 依更正後的預期判讀。

## 人工 smoke 結果（2026-12-16，Claude 代操作，Ben 授權）

- 授權與環境：使用者 11:4x 說「開始人工 smoke」（接續「勘誤與人工 smoke 裁示」第 3 題）。11:5x～12:54 由代操作員（子代理）分兩段執行，controller 抽查截圖與 log。HEAD `432d089`、`runClient`（不帶 testmod）單人，新建世界 `QC-M10-SP-20261216`（生存、允許作弊、和平）。
- 結果：4 項都 PASS。
  - 高階艙：扳下拉桿的同一秒，log 出現「外裝甲轉成自適應合金：寫入 5 格」，5 格基岩都是 `adaptive_alloy[deco=0]`。有電時挖原艙外裝甲、挖投影外裝甲，各出現對應提示；斷電後挖得動、掉合金；缺一角通電退回 7（登記檔 SchemaVersion 2、沒有 Tier）。
  - 投影：FIRST_WRITE 寫入 909 格（實際改變的格數，1331 格範圍內原本是空氣的不計）。夾層與門前通道清空，外框外的土保留。
  - 7×7×7 艙：投影寫入 227 格，門前與緊貼本體的地形保留；回家落在穿膜時的同一個 XYZ。
- 偏差：
  - 12:10 前景被搶約 7 秒（查無遠端連線，同一秒有 `SoftLandingTask.exe`），代操作員自行判斷繼續，沒有照說明先停；
  - 「斷電約 1 秒後挖得動」實際在 27 秒後才挖；
  - 頂上兩格基岩、夾層石頭用指令放；
  - 拉桿放在說明寫的位置，從通道地面碰不到，要站上臨時墊腳；
  - 為了補拍「已回到原本世界。」，第 4 項多做一輪出發與回家。
- 觀察：輝光交替送藍色 dust（亮度跟著光線）與白色 END_ROD 火花，夜裡外框角的 dust 很暗。這是 M9 既有的做法，兩種等級相同。
- 證據在 repo 外 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-16-m10\`（兩份派工說明、`notes.md`、截圖、log、世界複本）。這個資料夾已在 2026-12-16 依使用者指示刪除，見最上方一節。
  - `evidence-index.json` 330 檔，SHA-256 `5D63A6EBCE10FAB17D0B0FC96EFA92396DC6484C1B2DAA084D8BEA6824DC44D1`；controller 重驗 bad 0、missing 0、未收進索引 0。
  - 世界複本 manifest 的 SHA-256 是 `86C4B78C02381C783C36572AD39FFD25EEE6FEF91CEBFFA05167A3552C48F616`。
- 收尾：
  - 遊戲正常關閉（Gradle exit 0），沒有殘留的 Java；
  - 工作樹 HEAD 不變、porcelain 空；
  - `run/client-base`（含測試世界）保留，隨工作樹退役一起處理。
