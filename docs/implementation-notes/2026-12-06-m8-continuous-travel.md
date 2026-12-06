# M8 連續穿越：實作紀錄

本檔記錄 M8（連續穿越）的範圍裁示、Step0 與之後各 task 的實際狀態。本檔的「範圍裁示（2026-12-06）」節是 M8 範圍唯一的使用者決策來源，binding spec 據此定義技術契約；M7 沿用的規則見「沿用 M7 的常駐規則」節與 AGENTS。

## 最新：Step0（2026-12-06，只改文件）

狀態：M8 範圍已和使用者確認（六題都選建議項，見「範圍裁示（2026-12-06）」節）；工作樹與分支已開出；本筆補記 M7 結案的兩項事後裁示與 6 檔備份的刪除，更新 AGENTS 入口與「正確工作區」。binding spec 尚未起草，production 尚未改動。

### 基線

- 分支 `codex/m8-continuous-travel`，工作樹 `.worktrees/m8-continuous-travel`，2026-12-06 從 main `acec10fed3ed2f2d963e000d5cae0efa381f011f` 開出（`git worktree add -b`）。
- 開工前在主 checkout 唯讀核對（2026-12-06）：
  - 主 checkout 在 `main`，HEAD＝`main`＝`origin/main`＝`acec10f`，`git status` 乾淨；
  - annotated tag `m7`：object `33fc7c682b1ee661dd8a3b44e75604fbfa1e8d28`，peeled `f2b2c1c9781947b311a93ecb70e2e5206278971d`；
  - `git ls-remote`：`refs/heads/main` 與 `refs/heads/codex/m7-return-home` 都是 `acec10f`，tag 與本機相同；
  - `git worktree list`：主 checkout（`acec10f`）與 `.worktrees/m6-w10-m5-producer`（`a2d2b40`，detached）。
- `acec10f` 的 CI（以 `gh run list`／`gh run view` 讀回）：
  - run `47493653483`（`codex/m7-return-home` 的 push，attempt 1）completed／success，12 個 job 全 success（Windows 10 個、Ubuntu 2 個）；
  - run `47496572421`（main 的 push，attempt 1）completed／success。
- `.worktrees/m6-w10-m5-producer` 是完整回歸 W10 preflight 用的 producer，保留，本筆沒有動。
- 本 Step0 只改文件，沒有跑 Gradle 或任何 gate。

### M7 結案的兩項事後裁示（2026-12-05）

來源：使用者 2026-12-06 貼入本對話的接手提示詞（由前一個 controller 對話起草）。以下照錄題目、使用者選的選項標籤與選項說明；提示詞該節的標題寫明「（2026-12-05，AskUserQuestion）」，題目與選項由前一個 controller 撰寫。

1. 單一 job 重跑規則的「pin」。
   - 題目：「M7 結案文件 acec10f 已 push（CI 47493653483 跑中）。有一件事要請你事後確認：12-04 T8 文件 f2b2c1c 的 CI 有一個 job 偶發失敗，我沒問你就照「單一 job 重跑一次」規則重跑了，重跑後全綠，之後才快轉 main、打 tag m7。規則原文是「之後的 pin 若再遇到有證據指向環境的單一 job 失敗，同樣允許重跑該 job 一次」，但 f2b2c1c 只改文件、程式和 c1bcd9b 一樣，而 c1bcd9b 的那一次已經用掉。這裡的「pin」怎麼算？」
   - 使用者選：「每個 commit 各一次（建議）」。
   - 選項說明：「只改文件的 commit 也有自己的一次。這次重跑算合規，plan 的 :424、:426 維持勾選，文件裡的「待確認」改成你的裁示。理由：這條規則原本就是為了避免偶發失敗逼著一直換版；若只改文件的 commit 不能重跑，就得再推一筆文件才能拿到新 CI。」
   - 未選：「每個程式版本一次」。
   - 本筆的落實：CI 47320260196（`f2b2c1c`）的重跑合規；M7 plan :424、:426 維持勾選；M7 note、AGENTS、M7 plan 檔尾的「待使用者確認」改成已裁示。單一 job 重跑規則自此以 commit 計：每個 commit 一次（含只改文件的 commit）。
2. main 是否前進到 `acec10f`。
   - 題目：「結案文件 acec10f 只在 feature 分支，main 還停在 f2b2c1c，所以 main 上的 AGENTS 入口仍寫著「之後由使用者決定 main、tag、worktree 退役」。要不要把 main 也前進到 acec10f？」
   - 使用者選：「CI 綠後快轉到 acec10f（建議）」。
   - 選項說明：「等 acec10f 的 CI 全綠後，在主 checkout 執行 git merge --ff-only 到 acec10f，然後 push main 並讀回確認。tag m7 維持指向 f2b2c1c、不移動。這樣下一個 milestone 從 main 開出時，讀到的就是最新入口。」
   - 未選：「main 維持 f2b2c1c」。
   - 執行（接手提示詞的紀錄）：CI 47493653483 attempt 1 的 12 個 job 全 success（Windows 10/10）之後，main 以 `--ff-only` 前進到 `acec10f` 並 push，遠端讀回 main 與 feature 都是 `acec10f`，tag `m7` 不動。本對話開工時的唯讀核對（見「基線」）與此相符。
   - 這是一次性授權，已用掉；不外推為其他 main 前進的授權（controller 的讀法，比照 M5～M7 專屬裁示）。

### 6 檔備份資料夾的刪除（2026-12-06）

- 主 checkout 原本的 6 份未追蹤 docs 檔，M7 合併前移到 repo 外 `C:\Users\Ben\Documents\QC-main-untracked-backup-20261205\`，M7 文件寫「備份保留到使用者說可以刪」。
- 依前一個 controller 對話的紀錄（controller 的記憶，不是 tracked 文件；本對話沒有看到原話）：使用者 2026-12-06 指示「刪除6 份檔的備份資料夾避免佔用儲存空間到處有垃圾」；刪除前以 `git hash-object --no-filters` 核對 6 檔與 main `acec10f` 的 blob 全部相同，之後刪除（約 11 MB）。
- 本對話開工時核對：該路徑不存在。6 檔的內容由 main `acec10f` 的 tracked 版本保存（「納入 git 的使用者檔案」節，見 M7 note）。
- M7 人工 smoke 證據 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-04-m7\` 仍在（只讀）。

### Step0 的文件變更

- 新增本檔。
- AGENTS：「正確工作區」加 M8 工作樹；「目前接手入口」加 M8 段，12-05 段標為歷史，段首加補記，段內「待使用者確認」改成已裁示，備份刪除與 main 前進也補記；「Git 邊界與分支策略」的「M7 整合與工作樹退役專屬裁示」main 那一點補記備份已刪，其後新增「M7 結案事後裁示（2026-12-05）」照錄原文；「M7 CI 單一 job 偶發失敗重跑一次」段改成已裁示並註明沿用到 M8。
- M7 note「最新：M7 整合與工作樹退役（2026-12-05）」節與檔頭摘要：「待使用者確認」改成已裁示；備份刪除（三處）與 main 前進（兩處）補記。
- M7 plan :424、:426 行末與檔尾「2026-12-05：M7 整合（controller）」小節：「待使用者確認」改成已裁示。

### Step0 審查

- 一席文件審查：C0／I5／M8。5 項 Important 都是引號、對應或補記的缺口（轉述加了引號、Minor 處理的兩種說法互相矛盾、「T4 檔」的對應擅自加了例外、流程節沒有出處、M7 note 兩處漏補記），沒有不實事實；照錄的原文逐字相符，SHA、run id、tag 與備份資料夾狀態都以唯讀指令核過。
- fix1 後同席窄審：I-1～I-5 全部關閉，M-1～M-8 全部關閉（M-5 接受說明：提示詞該節標題寫明 AskUserQuestion）；另查出 4 項 Minor（T4 testmod 清單漏列、排除共用檔的依據只說一半、AGENTS 與本檔的收斂條文對應不完全一致、執行節奏一條的歸屬），依執行節奏在同輪修正，不再送複審。

## 範圍裁示（2026-12-06）

使用者以 AskUserQuestion 分兩次作答，六題都選建議項。題目與選項由本對話的 controller 撰寫；下面照錄題目、使用者選的選項標籤與選項說明，以及未選的選項。原文另存 M8 SDD `user-m8-scope-ruling-20261206.md`（gitignored，SHA-256 `3D4D4F03ECB38EE75FA449A8B0CC705A7E0FD6D3B26751BB0488DDAE3EF3ABF5`）。

### 1. M8 範圍

- 題目：「M8 要做哪些？「連續穿越」指：B（及之後各站）的投影艙走廊，除了 M7 的 HOME 門，再加回一般候選門，規則照 11-13 第 15 題「一律以 B 為準」：原艙門直接打開＝留在 B；同 seed 新宇宙以 B 的生成設定為基準；已去過的宇宙排除 B 與 A；走廊中途取消或藥效到期回 B。A 不能回時只鎖 HOME 門、一般門照常（M7 細節 a 已定）。另有 11-18 列為「放 M8」的四項：停用與拆除權限（現在任何玩家都能停用別人的原艙）、離線參與者（有人中途離線，收尾要等他重新上線）、原地重建艙（同位置重建可能抽到舊艙去過的宇宙而再次封存）、等待上限與狀態提示（例如目的地準備階段沒有等待上限、也沒有提示）。第 15 題的規則若要改，請用 Other 說明。」
- 使用者選：「只做連續穿越（建議）」。
- 選項說明：「M8 只做上述連續穿越，第 15 題四條規則照原樣；四項延後項目另開下一個 milestone。範圍小、較快合併 main 試玩；我判斷四項不依賴連續穿越，分開做不會重工。」
- 未選：「連續穿越＋四項」（說明：「同一個 milestone 一起做完才合併。少開一個 milestone，但 M8 會比 M7 更大，合併與試玩都較晚。」）；「連續穿越＋等待與提示」（說明：「只加「等待上限與狀態提示」：多站之後狀態更多，玩家較需要提示。其他三項延後到下一個 milestone。」）。

### 2. 往下走

- 題目：「到了 C 之後，C 的投影艙能不能再出發到 D、E…（一直往下走）？」
- 使用者選：「可以一直往下（建議）」。
- 選項說明：「每一站的投影艙都以自己所在的宇宙為準：從 C 出發時，同 seed 以 C 的生成設定為基準，已去過的宇宙排除 C 與 A（B 可以是候選）。規則和從 B 出發完全相同，不用另外計站數。」
- 未選：「只到 C 為止」（說明：「從 B 可以到 C，但 C 的投影艙只能走 HOME 門回家、沒有一般門。要另外記「這是第幾站」，多一條規則與對應測試。」）。

### 3. C 的回家門

- 題目：「在 C（或更後面的站）點 HOME 門，要回到哪裡？」
- 使用者選：「回原艙 A（建議）」。
- 選項說明：「沿用 M7：A 永遠是家，任何宇宙裡由這座艙產生的投影艙都能回家，落點是 A 原艙同座標；HOME 門鎖住的條件（A 供電、啟用、結構完整）也照 M7。想回 B 只能靠一般門剛好抽到 B 這個「已去過的宇宙」。」
- 未選：「回上一站」（說明：「C 的 HOME 門回 B，B 再回 A，一站一站退回。要記錄整條路線，回到 B 時還要確認 B 的艙仍可用；改動較大，也和 M7「A 是家」的說法不同。」）。

### 4. 切分

- 題目：「M8 要一次做完再合併 main，還是拆成多次合併？（若第 1 題納入延後項目，也一併決定先後）」
- 使用者選：「一次做完，穿越優先（建議）」。
- 選項說明：「連續穿越整套做完、驗收後才合併 main、打 tag；若納入延後項目，排在連續穿越之後、同一次合併。內部 task 由我寫進 plan 並經審查。理由：每次合併都要一輪完整回歸、同 SHA CI、人工 smoke 與整分支審查，次數越少總成本越低。」
- 未選：「分次合併」（說明：「先做「B 走一般門到 C」並合併試玩，其餘部分各自再合併。較早能玩，但每次合併都多一輪完整回歸、CI、人工 smoke 與審查。」）；「延後項目優先」（說明：「若第 1 題納入延後項目，先做延後項目，再做連續穿越，最後一次合併。」）。
- 第 1 題沒有納入延後項目，所以本題只決定「一次做完再合併」。「合併 main、打 tag」是完成目標；實際的 main 合併與 tag 仍各自另問（AGENTS「Git 邊界與分支策略」，controller 的讀法）。

### 5. 常駐規則

- 題目：「M7 的常駐規則要不要沿用到 M8？①只以 Windows 驗證（Ubuntu CI 照跑不擋、不修 Linux 問題、不加 Ubuntu 專屬測試）；② AccessDenied（含追得到的連坐）每個 code pin 可換新 nonce 自動重跑 2 次；③ M5 熔岩偶發：CI 同簽章不擋，本機完整回歸每個 code pin 可重跑 1 次；④ CI 單一 job 有環境證據可重跑一次（每個 commit 一次）；⑤ M7 收斂與節奏：完成定義只四件事（正常操作可玩、完整回歸＋同 SHA CI、人工 smoke、合併＋tag）、每片 1 實作＋規格品質 2 席並行、fix round 由提出的那席窄審、Minor 只進技術債表、權限內自己決定不問；⑥改 spec、縮小驗收、放寬時限、加 CI 段仍要問你。另外「完整回歸不得跨本機午夜」是我的執行規則，腳本修好前照做。」
- 使用者選：「全部沿用（建議）」。
- 選項說明：「①～⑥照 M7 原文沿用到 M8；M7 專屬的字眼（例如 GameTest 段名、T4 檔）由我在 Step0 寫明 M8 的對應。」
- 未選：「沿用，但加 CI 段免問」（說明：「①～⑤沿用；⑥的「加 CI 段」改成我自行加段、事後回報（改 spec、縮小驗收、放寬時限仍要問）。M7 期間每次加段都停下問過你。」）；「只沿用①～④」（說明：「驗證與偶發處理沿用；⑤收斂裁示不沿用，到 M8 後段視情況再定。⑥是既有底線，照舊。」）。
- M8 的對應見下方「沿用 M7 的常駐規則」節。

### 6. 人工 smoke

- 題目：「M8 收尾的人工 smoke（實際開遊戲試玩連續穿越）由誰操作？」
- 使用者選：「由 Claude 代操作（建議）」。
- 選項說明：「比照 M7：自動操作測試世界並截圖留證，結果寫進驗收清單；開始前仍會再問你一次。」
- 未選：「我自己操作」（說明：「由你照清單操作並回報結果，我整理成驗收紀錄。」）；「收尾時再決定」（說明：「現在不定，M8 收尾時再問。」）。
- 這是操作方式的決定，不是現在就授權代操作；開始前仍要另問。

## 範圍摘要（controller 的整理，以上方原文為準）

- 從 B（及之後各站）的投影艙出發時，走廊同時有 M7 的 HOME 門與一般候選門。一般門的規則照 M7 note 範圍裁示第 15 題「一律以 B 為準」，並依第 2 題選項說明「每一站的投影艙都以自己所在的宇宙為準」推廣到每一站（下列的「當站」）：
  - 原艙門直接打開、不穿越，代表留在當站；
  - 「同 seed」類的新宇宙以當站的生成設定為基準；
  - 「已去過的宇宙」排除當站本身，也不包含 A（回 A 走 HOME 門）；
  - 走廊中途取消或藥效到期，回到當站。
- 可以一直往下走（C→D→…），不計站數。
- 任何一站的 HOME 門都回原艙 A 同座標；HOME 門鎖住的條件照 M7。
- A 不能回時只鎖 HOME 門，一般門照常（M7 note 範圍裁示第 14 題細節 a 的最後一句「到第二個 milestone 走廊有其他門時，改成只鎖回家門。」）。
- 沿用 M7 範圍裁示第 8 題：同一座艙的所有端（A 原艙與各站投影艙）同時只能有一趟旅程。這一條使用者本輪沒有重新作答，是 controller 依 M7 裁示的沿用。
- 一次做完再合併 main。

## 沿用 M7 的常駐規則（第 5 題「全部沿用（建議）」）

以下是第 5 題①～⑥在 M8 的對應。對應方式與 M7 專屬字眼的換算是 controller 依第 5 題選項說明所寫，不是使用者逐條裁示；各規則的原文在 AGENTS「目前接手入口」下方的各常駐規則段與 M7 note。

- ① 只以 Windows 驗證：AGENTS「Windows 優先驗證（使用者 2026-11-24）」段原樣沿用。結案只要求本機 Windows 門檻與 CI 的 Windows 各 job success；Ubuntu 結果一行照錄、不採計、不修。
- ② AccessDenied：AGENTS「M7 Windows atomic-move AccessDenied 單次重跑規則」連同 2026-11-25 擴充與 2026-12-01 額度改兩次，原樣沿用：唯一起點是真實 AccessDenied（含追得到的連坐）時，同一個 code pin 可換新 nonce 自動重跑 2 次，第 3 次停下回報；只改 docs 不重置次數。額度是每個 M8 code pin 各 2 次，M7 各 pin 的計數不帶入 M8。
- ③ M5 熔岩偶發：AGENTS「M5 投影不變格熔岩偶發的 CI 處理」與「…本機完整 run-all 處理」兩段原樣沿用（只限完全相同的簽章）。本機完整 run-all 的重跑額度是每個 M8 code pin 1 次，M7 的計數不帶入。
- ④ CI 單一 job 重跑：AGENTS「M7 CI 單一 job 偶發失敗重跑一次」段，依 2026-12-05 第 1 題裁示以 commit 計：每個 commit 一次（含只改文件的 commit）；需有證據指向環境，第二次或追不到環境證據就停下。
- ⑤ 收斂與節奏：AGENTS「M7 完成定義與收斂」與「M7 執行節奏」兩段。M8 的對應：
  - 完成定義（收斂裁示第 0 條）四件事：(a) 玩家能用正常操作（紅石、親手關門、點門、過膜）從 B（及之後各站）經一般門到下一個宇宙，並能從任一站經 HOME 門回到原艙 A，看得到提示；(b) 最終 code pin 的本機 Windows 完整 run-all 自然 `END ALL exit=0`，同 SHA CI 的 Windows 各 job 全 success；(c) 人工 smoke 有結果；(d) main ff-only 與 tag `m8`（實際執行仍各自另問）。不在這四件事裡的工作，除非是審查的 Critical／Important，一律不做。(a) 的措辭是 controller 對 M7 (a) 的換算，binding spec 起草時以本節為準。
  - 第 1、2 條（T7 的切片與原生鏈範圍）是 M7 T7 專屬，不直接沿用；M8 的切片、原生鏈與 mutation 範圍由 spec 與 plan 定、經審查，mutation 只做 plan 列出的項目。
  - 第 3 條：不回補 M7 的證據，M7 未勾的核取框維持現狀與行末註記；M8 也以各 task 的結案為準，不以核取框數量為準，M8 前面 task 的證據同樣不回補。
  - Minor 的處理：以 M7 原文為準（第 5 題選項說明「①～⑥照 M7 原文沿用到 M8」）。題目⑤的「Minor 只進技術債表」是 controller 的簡述；M7 原文有兩處：執行節奏（2026-11-29）的「Minor 不送複審：同輪修或併下一片 Step 0」（這一條在 AGENTS 標為 M7 controller 的落實，不是使用者原話），以及收斂裁示第 5 條「Minor 記入第 4 條的表，不修」（只講整分支審查）。M8 的讀法（controller 的讀法，不是使用者裁示）：各片審查的 Minor 可同輪修或併下一片 Step 0，不送複審；task 結案時仍沒有做的，以及整分支審查的 Minor，列進本檔「M8 已知限制與技術債」表（一行一項），不修。這與 M7 技術債表表頭的做法一致（「已在後續片處理的 Minor 不列」）。收斂裁示第 4 條本身是 M7 T8 的指定清單，不直接沿用。
  - 第 5 條（T8 只做的事）：M8 的最後一個 task 比照辦理（最終 code pin 之後只有 docs 時沿用該 pin 的完整回歸與同 SHA CI；交付負控只補沒涵蓋的；整分支規格、品質兩席並行；人工 smoke 清單；文件；main、tag、工作樹退役各自另問）。
  - 第 6 條：`m7-ci-gametest.ps1` 只讀 `latest.log` 的限制還沒修，「完整回歸不得跨本機午夜」照舊是 controller 的執行規則。
  - 第 8 條：每片 1 個實作加規格、品質 2 席審查並行；fix round 只由提出的那一席窄審；盤點與彙整由子代理自己讀檔，不再往下開子代理；每個 task 的結案文件一次，一個起草加一席審查；note 的結案節只記最終證據。
  - 執行節奏（2026-11-29）：權限內自己決定並記錄、Minor 不送複審（同輪修或併下一片 Step 0）、兩席並行、push 後不等同 SHA CI 就開下一片（CI 在背景讀回，各片結案仍以自己的同 SHA CI 為準）；安全底線不變（不假造、原判保留、git 規則、額度、權限）。
  - 第 9 條其餘的底線照舊：Critical／Important 清零才往下、原判保留、不假造、git 規則。
- ⑥ 仍要問使用者：改 spec、縮小驗收、放寬時限、加 CI 段，以及「改 T4 檔」。「T4 檔」在 M8 的範圍（controller 的對應，不是使用者裁示）：
  - 範圍：M7 Task 4 新增的 HOME 收尾核心 `src/main/java/dev/quantumchamber/collapse/HomeClosure.java`、`HomeRootFence.java`；M7 期間同樣被稱為 T4 檔的 `HomeRootTickets.java`（M7 note T7-1 D-4）；T4 的 testmod 檔 `M7HomeClosureGameTests`、`M7HomeClosurePhases`、`M7HomeChainPhases`（M7 plan :912）、`M7HomeCloseWindowMixin`、`M7HomeFenceStartupProbe`、`M7HomeReceiptWindowMixin`、`M7NativeSaveFault`（T4 P2 的故障注入）。
  - 不算在內：T4 修改過的共用檔（例如 `SuperpositionSessionManager`、`OriginDoors`、`SessionRecoveryState`），以及 T4 新增、之後被 T7 依 M7 plan :372 修改的原生 probe 入口 `M7HomeProbe`。依據是 M7 的實際做法：T6-4～T7-2 依 plan 修改過 `SuperpositionSessionManager`（例如 `f3c0399`、`6daad7f`）與 `OriginDoors`（例如 `0928b30`、`516fee5`），沒有另問。
  - M7 的 `f3c0399`、`6daad7f` 也依 plan 改了 `HomeClosure`，同樣沒有另問；M8 對上列核心檔要求「plan 列出也要問一次」，比 M7 的實際做法嚴，這是 controller 的選擇。
  - 做法：M8 plan 若列出要改上列的檔，在 plan 審查清零之後、實作之前，就這些檔問使用者一次；plan 沒有列出、實作中才發現要改時，改之前先問。plan 由 controller 撰寫與派審，所以不以「plan 已列出」當成授權。
- M7 GameTest 的段：既有 M7 七段（`Main`、`Corridor`、`Select`、`Passage`、`HomeDoor`、`Entry`、`EntryTrip`）與 `Scale` 照跑。M8 新增的 GameTest 放進所屬類別的段；要新增 M8 段時依⑥先問使用者（AGENTS「M7 驗證分段與新案放段」段的放段原則與加段接線照用）。Windows default GameTest 步驟上限 45 分鐘、Ubuntu 略過沒有本平台案例的段，都照現行設定。
- 「完整回歸不得跨本機午夜」：controller 的執行規則，照 AGENTS 該段執行，直到腳本修好。

## 不在 M8 範圍

- 11-18 列為「放 M8」的四項，依第 1 題改到下一個 milestone：停用與拆除權限、離線參與者、原地重建艙、等待上限與狀態提示。下一個 milestone 的名稱與範圍另和使用者確認。M7 spec v1.6 E 節寫的「原地重建屬 M8」「權限屬 M8」也因此改到下一個 milestone，M8 spec 要寫明這一點。
- 只記為已知行為（M7 spec v1.6 E 節，照舊）：PREPARE 無限等待、投影清空容器、不調整 Y；還沒選門就被系統整組送回艙內之後可能立刻再出發。
- HOME 門「回上一站」、限制只到 C（第 2、3 題未選）。
- M7 note「不在 M7 範圍」節列為未排程或另開的：在 B 新蓋的艙作為新起點；艙的外觀與結構改版；完整狀態提示與探險紀錄；專屬 Nether／End family（`FamilyCapabilityVersion` 維持 0，平行宇宙只有主世界）；可逆佔位、自選已知航路、任意生物或載具旅行。
- M7 技術債表的項目（M7 note「M7 已知限制與技術債」節）不在 M8 範圍，除非 M8 的審查判為 Critical／Important。

## 流程

來源：使用者 2026-12-06 貼入本對話的接手提示詞（由前一個 controller 對話起草，比照 M7 note「流程指示」節的前例）。相關原文：

- 「Step0（只改文件）：在新分支補記上面兩項 12-05 裁示與 M8 範圍裁示原文，更新 AGENTS 入口與「正確工作區」；一席審查後 commit、push。」
- 「binding spec → 獨立審查 C/I 清零 → plan → 獨立審查 C/I 清零 → Subagent-Driven Development。每片一個 implementer，規格、品質兩席並行審查；fix round 由原 implementer 修，由提出問題的那一席窄審；Critical／Important 清零才進下一片。」
- 「production 改動走完整門檻：具名 RED→GREEN、plan 列出的 mutation、focused、Windows 本機完整回歸（pwsh -NoProfile -File scripts/verification/run-all.ps1，要自然 END ALL exit=0）、push 後同 SHA CI 的 Windows 各 job success。只改測試、腳本或文件：一席審查＋定向驗證＋CI。」
- 「跑任何會做 W10 preflight 的入口之前，照 scripts/verification/README.md 核對 W10 producer，console 用 UTF-8（code page 65001）。」
- 「正常 push 有持續授權。合併 main、打 tag、人工代操作、退役 worktree、刪除備份，各自另問使用者。」
- 「改 spec、縮小驗收、放寬時限、加 CI 段，都要問使用者。」

controller 的讀法（不是使用者裁示）：

- 審查清零就接著做下一步，不另等整份 spec 或 plan 的核可（比照 M7 流程指示「審查清零就直接往下做（建議）」）；本檔未涵蓋、需要使用者決定的玩法問題才停下詢問。
- 「只改測試、腳本或文件：一席審查＋定向驗證＋CI」與 production 的完整門檻並列，讀為免 mutation 與本機完整回歸（和 M7 note「流程指示」節沿用自 M6 B+C 的那一條相同）。
- binding spec 路徑 `docs/superpowers/specs/2026-12-06-m8-continuous-travel-design.md`，plan 路徑 `docs/superpowers/plans/2026-12-06-m8-continuous-travel.md`；SDD workspace `.superpowers/sdd/2026-12-06-m8-continuous-travel/`（gitignored）。

## M8 已知限制與技術債

（目前沒有項目。）

## 下一步

1. 本筆 Step0（審查已清零）逐檔 stage、commit、正常 push → 讀回同 SHA CI。
2. 起草 binding spec：先唯讀盤點 M4～M7 的候選門、塌縮、投影與 HOME 程式，對照「範圍摘要」寫技術契約，送獨立審查。
