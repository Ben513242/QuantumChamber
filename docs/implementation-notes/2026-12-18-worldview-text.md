# 世界觀文字（README 世界觀一節＋手冊序章）

- 依據：使用者 2026-12-18 的世界觀筆記 `docs/worldview/2026-12-18-user-worldview-notes.md`，以及下方 Step0 的任務選擇。
- spec：`docs/superpowers/specs/2026-12-18-worldview-text-design.md`（小任務，spec 內含實作與驗證，不另寫 plan；controller 的決定）。

## 最新：整合與發布 1.3.1（2026-12-18）
- 使用者 21:5x 選「照終稿發布並退役（建議）」，原文在文末「整合裁示」節。
- main：以 `--ff-only` 從 `4870c020` 前進到 `078a494f`（21:56 push），再前進到這份整合紀錄。
- tag：annotated tag `v1.3.1`（物件 `2e1d44ee`）的 peeled 是 `c961fa65`，21:56 push。升版 commit `c995af8d` 和 `c961fa65` 是同一次 push，CI 跑在 `c961fa65`，程式相同。
- GitHub Release：https://github.com/Ben513242/QuantumChamber/releases/tag/v1.3.1（Latest）。
  - 附檔 `quantumchamber-1.3.1.jar`：從 run 50301015717 的 artifact `quantumchamber-jars` 取出，1,799,441 bytes，SHA-256 `8973ee22c11ffe6bd382bff58ce3324af1db81fa1e1373cf534a990cdd05b038`。不含 testmod、gametest、Fixture；Probe 只有 `ModPresenceProbe`；序章兩個 key 與 10 頁的戰利品表都在 JAR 裡。
  - 說明：CHANGELOG 1.3.1 段加英文摘要。
- 發布前的證據：
  - push CI run 50301015717（`c961fa65`）success；
  - 一席審查 0 發現；
  - 人工 smoke W1～W3 PASS。
  - 重型 CI 照使用者 20:4x 第 2 題不跑（只適用這一次）。
- main（run 50309862498，`078a494f`，21:56～22:35）與 tag（run 50309867853，`c961fa65`，21:56～22:24）的 push CI：兩輪都 success（`build`、`windows-native`；重型 job 照 CI 精簡規則 skipped）。這份整合紀錄只改文件，push 不跑 CI。
- 工作樹 `.worktrees/worldview-text`：在這份整合紀錄併進 main 之後退役，連同 smoke 世界 `Worldview-smoke`；分支 `codex/worldview-text` 保留。退役結果由下一個任務記錄。

## Step0（2026-12-18）

### 開工
- 18:2x 開工。工作樹 `.worktrees/worldview-text`，分支 `codex/worldview-text`，從 main `4870c020` 開出。

### 任務選擇
- 使用者原話：「規劃下一任務先從那份世界觀筆記找改動與風險小有問題問我」。
- controller 先核現況：
  - 「量子艙、量子態、走廊、合金」除了 lang，還寫死在 31 個 Java 檔的 165 個字串裡，其中 3 個是保護檔（`HomeClosure`、`HomeRootFence`、`HomeRootTickets`）；
  - 所以改名不算小改動。
  - 偏移度若現在就顯示，會和實際地形不符（每個宇宙都是同 seed 的原始地形）。
- AskUserQuestion（題目與選項由 controller 撰寫，3 題都選建議項）：
  1. 題目：「下一個任務從世界觀筆記挑「改動小、風險低」的項目，範圍要哪一種？（改名在程式裡有 31 個檔、165 個字串，不算小改動；偏移度現在顯示會和實際地形不符。）」
     - 選：「世界觀文字，不改名（建議）」——「README 開頭補一段世界觀（薩丁格的貓、外殼抵銷外界信號、藥效讓空間變走廊、盒子拆掉還能重建接回），手冊加一頁序章。只動文件、兩句字句與手冊資料檔，不動玩法與存檔。」
     - 未選：「世界觀文字＋盒子狀態用語」、「連顯示名稱一起改」。
  2. 題目：「世界觀文字裡，遇到還沒做出來的設定（偏移度、獨立門廊、盒子自動重生、被搬走）要怎麼寫？」
     - 選：「只寫已經做到的（建議）」——「文字只描述玩家真的會遇到的事，例如「盒子拆掉後，在原位重蓋就能重新連上」，不寫「想著那個世界就會重生」。不會讓玩家以為有這些功能。」
     - 未選：「用傳聞語氣寫進去」。
  3. 題目：「世界觀文字裡的名稱要怎麼用？（提醒：「退相劑」的「退相干」在物理上是疊加態消失，和「藥讓人進入疊加態」的意思相反。）」
     - 選：「只用現在的名字（建議）」——「沿用量子艙、量子態藥水、量子走廊、自適應合金，和遊戲裡看到的一致。新名字等之後決定改名時再用。」
     - 未選：「介紹裡並列新名字」。
  - 第 1 題選項說明裡的「薩丁格」是 controller 撰寫題目時的錯字，正確是「薛丁格」；原文照錄。

### G1 工作樹的退役紀錄（2026-12-18 18:1x，controller 執行）
- 依據：G1 note「整合裁示」節第 4 題（使用者選「退役，分支保留（建議）」）。
- 刪前核過：
  - 工作樹乾淨，HEAD 等於 origin（`4870c020`）；
  - 沒有 java 程序；0 個 junction；
  - smoke 世界 G1-smoke 的 `session.lock` 能獨占打開；
  - 共 40,127 檔。
- `git worktree remove --force` 報 Filename too long。改用 PowerShell `Remove-Item -LiteralPath` 刪除寫死的路徑，再 `git worktree prune`。
- 讀回：
  - `git worktree list` 只剩主 checkout（`4870c020`）與 W10 producer（`a2d2b404`）；
  - 分支 `codex/g1-chamber-status` 本機與 origin 都是 `4870c020`；
  - 主 checkout 乾淨。
- G1 的 SDD 工作區（ledger、各片報告、Fable 審查報告）在工作樹的 `.superpowers/` 裡，一起刪了；需要的內容都已寫進 G1 note。repo 外的 smoke 證據 `QC-acceptance-evidence\2026-12-18-g1\` 保留。

### main 與 tag `v1.3.0` 的 CI 讀回
- 都是 attempt 1、結論 success（18:08 讀回）：
  - run 50267692750（main push，`f6ef1e24`，17:35～18:06）：`build`、`windows-native` success；
  - run 50267724500（tag `v1.3.0` push，`994b885c`，17:36～17:59）：`build`、`windows-native` success。
- 五個重型 job 照 CI 精簡規則 skipped。整合紀錄 `4870c020` 只改文件，push 不跑 CI。

## spec 審查與確認（2026-12-18）
- spec v0.1 經一席真實性審查（sonnet）：0 Critical、4 Important、5 Minor，v0.2 全數處理。
  - Important：
    - 遊戲沒有「抵銷信號」的機制，拿掉；
    - 「拆不動」補上條件（有電或旅程中），並修正和標題的矛盾；
    - 「進走廊」補上要先供電、從艙內關門；
    - 「接管」要等新艙抽到舊艙去過的宇宙，玩家不能指定。
  - 另外：少數的門哪裡都不去；英文用 many、Adaptive Alloy；舊手冊頁數固定、文字隨語言檔；README 的「共 8 頁」要改。
- 確認（AskUserQuestion，題目與選項由 controller 撰寫，2 題都選建議項；字句全文附在選項的預覽裡，就是 spec 附錄 A、B）：
  1. 題目：「README 開頭要新增的「世界觀」一節這樣寫可以嗎？（只寫現在做得到的事。有兩處偏離你的原文：「抵銷外界的信號」沒寫，因為遊戲裡反而要從外面接紅石供電；「封閉的空間變成走廊」寫成「進入一條量子走廊」，因為實際上是人被送進走廊。全文見右側預覽。）」
     - 選：「可以，照這版（建議）」——「放在 README 英文摘要之後、「下載與安裝」之前。」
     - 未選：「我要改字句」。
  2. 題目：「《量子艙手冊》最前面要加的兩頁序章這樣寫可以嗎？（手冊會變成 10 頁；每頁都在 13 行以內。英文受頁寬限制比中文精簡，意思相同。已經拿到手冊的玩家，舊書不會多出序章。全文見右側預覽。）」
     - 選：「可以，照這版（建議）」——「加兩個中英文字句與手冊資料檔，測試跟著改成 10 頁。」
     - 未選：「我要改字句」。

## 實作結案（2026-12-18）
- 改動：
  - 手冊序章兩頁，zh_tw、en_us 各 2 個 key，戰利品表把它們放在最前面，手冊共 10 頁；
  - README「## 世界觀」一節；G1 節改成 10 頁，並寫明舊手冊不會多出序章；
  - CHANGELOG「下一版」段；
  - G1LangTest、G1GuideGameTests 改成 10 頁。
- 書頁行數（換行模擬）：zh 9／10、en 13／13，都在 13 行以內。
- Tier 1（controller 讀證據核過）：`gradlew test` 1654 案、0 失敗；`wv-default` PASS，239 案、0 失敗（手冊 3 案都跑到）；JAR 檢查 PASS。
- 一席審查（sonnet）：核可，0 發現。字句用腳本和 spec 附錄逐字比對；兩份 lang 都是 CRLF、key 集合相同。
- 遺留：「舊手冊頁數固定、文字隨語言檔更新」是依原版行為推論，沒有實測。

## 版本、重型 CI 與 smoke 的裁示（2026-12-18 20:4x，AskUserQuestion，題目與選項由 controller 撰寫，3 題都選建議項）
1. 題目：「世界觀文字（README 世界觀一節＋手冊序章兩頁）做完了，審查 0 發現，一般 CI 正在跑。要不要發新版？（手冊序章是放在模組 JAR 裡的資料，玩家要更新 JAR 才看得到；README 合併 main 就生效。）」
   - 選：「1.3.1，發 Release（建議）」——「只改文字與手冊內容，升修訂號。CHANGELOG 的「下一版」改成 1.3.1；合併 main、打 tag、發 Release 前仍給你終稿。」
   - 未選：「先不發行，只合併 main」。
2. 題目：「依規則，合併 main 前要在分支手動跑重型 CI（約 70 分鐘，13 個 job）。這次只動了兩個語言檔各 2 句、手冊資料檔、兩個測試與文件，沒有碰任何程式邏輯；重型 CI 測的是旅程、回家、跨重啟這些完全沒動到的部分。一般 CI（Windows 與 Ubuntu 的 JUnit、default 與 M5 GameTest）會驗到這次的改動。這次要跑重型 CI 嗎？」
   - 選：「這次不跑（建議）」——「只以一般 CI 綠燈為準。驗證成本比改動重很多；這是只適用這一次的例外，記進 note，不改規則。」
   - 未選：「照規則跑」。
3. 題目：「人工 smoke 只要看手冊序章兩頁的實際版面（中英文各一次，確認字沒有超出頁面）。要怎麼做？」
   - 選：「Claude 代操作（建議）」——「和 G1 一樣的流程：開開發 client、新建測試世界、拿合金拿到手冊，翻前兩頁截圖，中英文各一次，約 10 分鐘。期間會佔用螢幕與鍵鼠，可以約開始時間。」
   - 未選：「我自己看」、「這次不做」。
- controller 的讀法：第 2 題的例外只適用這一次，AGENTS 的規則不變。第 3 題沒有約時間，送出鍵鼠輸入前先告知使用者。

## 人工 smoke（2026-12-18 21:25～21:32，Claude 代操作）
- 開始前問使用者「現在可以開始嗎？」，選「現在開始（建議）」。
- W1～W3 全部 PASS，沒有發現 bug：
  - 手冊共 10 頁，序章中文 9／10 行、英文 13／13 行，字都在頁內；
  - 本 mod ERROR 0、WARN 0。
- controller 抽看中文第 1 頁、英文第 2 頁的截圖，和回報一致。紀錄在 `docs/manual-acceptance/2026-12-18-worldview-text-smoke.md`，證據在 repo 外的 `QC-acceptance-evidence\2026-12-18-worldview\`。
- CI：`511ac224`（run 50297655424）、`c961fa65`（run 50301015717）的 push CI 都 success。依使用者第 2 題，這次不跑重型 CI。

## 整合裁示（2026-12-18 21:5x，AskUserQuestion，題目與選項由 controller 撰寫）
- 題目：「世界觀文字（1.3.1）全部完成：一般 CI 綠（run 50301015717，commit c961fa65；照你的裁示這次不跑重型 CI）、審查 0 發現、人工 smoke 3 項 PASS。發布終稿：① main 以 --ff-only 從 4870c020 前進到分支目前的 078a494f 並 push；② 在 c961fa65 建 annotated tag v1.3.1 並 push（升版 commit c995af8d 和它同一次 push，CI 跑在 c961fa65，程式相同）；③ 發 GitHub Release v1.3.1（Latest），附 run 50301015717 建出的 quantumchamber-1.3.1.jar，說明用 CHANGELOG 1.3.1 段加英文摘要；④ 整合紀錄寫進 note，再把 main 快轉過去；⑤ 之後退役工作樹 .worktrees/worldview-text（連同 smoke 世界 Worldview-smoke），分支保留。要照這份終稿做嗎？」
- 選：「照終稿發布並退役（建議）」——「依序做①～⑤；push 前先核時間；main 與 tag 的 CI 讀回後寫進整合紀錄。工作樹退役結果由下一個任務記錄。」
- 未選：「發布，但先保留工作樹」、「先不要發布」。
- 這些授權只用這一次，不外推為其他 main 前進、tag 或刪除的授權（controller 的讀法，比照前幾次）。
