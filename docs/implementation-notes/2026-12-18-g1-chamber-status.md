# G1：艙體狀態查詢＋新手指引

- 依據：核心玩法設計文件 `docs/QuantumChamber_Gameplay_Core_Design_v0.1.md` 的 G1（第 8.2、8.3、15.2、16 節）；使用者 2026-12-18 的任務選擇（原文在下方 Step0）。
- spec：`docs/superpowers/specs/2026-12-18-g1-chamber-status-design.md`（v1.0，文末是實作後修訂 R-1～R-19）；plan：`docs/superpowers/plans/2026-12-18-g1-chamber-status.md`（v0.4）；人工 smoke：`docs/manual-acceptance/2026-12-18-g1-manual-smoke.md`。

## 最新：整合與發布 1.3.0（2026-12-18）
- 使用者 17:3x 四題都選建議項，原文在文末「整合裁示」節：照終稿發布、同意 5 條規則補充並知悉出生點保護的限制、同意 2 條驗收範圍、整合後退役工作樹。
- main：以 `--ff-only` 從 `afb1e1b` 前進到 `f6ef1e24`（17:35 push），再前進到這份整合紀錄。
- tag：annotated tag `v1.3.0`（物件 `e951381d`）的 peeled 是 `994b885c`，17:35 push。升版 commit `7aa5a81e` 和 `994b885c` 是同一次 push，CI 與重型 CI 都跑在 `994b885c`，程式相同。
- GitHub Release：https://github.com/Ben513242/QuantumChamber/releases/tag/v1.3.0（Latest，不是 draft 或 prerelease）。
  - 附檔 `quantumchamber-1.3.0.jar`：從 run 50248971144 的 artifact `quantumchamber-jars` 取出，1,798,870 bytes，SHA-256 `b45d59fe75d9940589fc03860d960bc7851f949354c272e004ade9f32a02ae6d`。不含 testmod、gametest、Fixture；Probe 只有合法的 `ModPresenceProbe`。
  - 說明：CHANGELOG 1.3.0 段的內容加英文摘要。
- 發布前的證據：
  - 重型 CI run 50248970550（`994b885c`）13 個 job 全 success；
  - `994b885c` 的 push CI run 50248971144 success；
  - 人工 smoke S1～S9 PASS（Claude 代操作）。
- main（run 50267692750，17:35～18:06）與 tag（run 50267724500，17:36～17:59）的 push CI：兩輪都 success（`build`、`windows-native`；五個重型 job 照 CI 精簡規則 skipped）。這份整合紀錄只改文件，push 不跑 CI。
- 工作樹 `.worktrees/g1-chamber-status`：在這份整合紀錄併進 main 之後退役，連同裡面的 smoke 世界 `G1-smoke`；分支 `codex/g1-chamber-status` 保留。退役結果由下一個任務記錄。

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

### 現況盤點（唯讀子代理，09:3x，controller 抽核 `ChamberControllerBlock.onUse`）
- 一般右鍵（不論手上拿什麼）＝開關門，會觸發出發或結束旅程；空手蹲下右鍵＝切換啟用。控制器沒有覆寫「拿物品使用」，所以拿指定物品、不蹲下的右鍵可以在開關門之前攔下。
- 可以純讀、不載入區塊、不取票的來源：
  - 控制器 block entity 的欄位；
  - 登記紀錄（啟用、拆除、等級、最後電位）；
  - `ChamberSessions.localPresence`；
  - `entryStatus`（會讀 catalog 檔，與現行每 20 ticks 的負載同級）；
  - `HomeEndpointAuthority.checkRoot`（A 沒載入時回 UNKNOWN）；
  - 出發資格預覽 `evaluateReadiness`／`evaluateEntryReadiness`（要自備區塊已載入的檢查）。
- 不可在查詢裡呼叫：
  - 供電協調刷新（會寫狀態、登記、開旅程）；
  - `DepartureRootCheck.check`（會開等待段、取票）；
  - 「讀一次就清」的 `consumeStartRejection`、`consumeClosedDoorNotice`；
  - 開關門與切換啟用。
- 新手指引：
  - 沒有「登記一座艙」「喝藥水」的程式鉤子；
  - 原版成就準則（拿到物品、放下方塊、效果改變）可以純用資料做；
  - 成就獎勵可以送物品；
  - 目前沒有任何書本物品。
- 沒有「艙的擁有者」；現有訊息都不列其他玩家的名字。

## 設計裁示（2026-12-18 09:4x，brainstorming，AskUserQuestion，題目與選項由 controller 撰寫，4 題都選建議項）
1. 題目：「G1 要用什麼動作查看一座艙的狀態？（一般右鍵是開關門、空手蹲下右鍵是切換啟用，這兩個不能動。查看本身不改世界、不載入區塊。）」
   - 選：「指令＋拿望遠鏡右鍵（建議）」——「兩種都可以，結果相同：① /quantumchamber status 查準星指著的控制器；② 不蹲下、拿望遠鏡對控制器右鍵（「觀測」量子艙，用到紫水晶、和合金同源）。代價：拿著望遠鏡右鍵控制器不再開關門。」
   - 未選：「只用指令」、「只用拿物品右鍵」。
2. 題目：「查看的結果要怎麼顯示？（右側是「投影艙、原艙沒電」時的示意字句，最後字句寫在 spec 裡再給你確認。）」
   - 選：「聊天欄多行報告（建議）」——「在聊天欄列出 5～7 行，只有查看的人看得到；可以捲回去看。內容包含「現在能不能出發、為什麼、下一步怎麼做」。」
   - 未選：「actionbar 一行摘要」、「actionbar 摘要＋指令看詳情」。
3. 題目：「新手指引要用什麼形式？（目前只有配方書會在拿到紫水晶碎片、合金時解鎖配方；「量子探險」成就分頁要到第一次抵達才出現。）」
   - 選：「成就步驟＋一本手冊（建議）」——「新增一串「蓋艙」成就：拿到合金 → 放下控制器 → 喝量子態藥水 → 第一次抵達，每個的說明就是下一步要做什麼。第一個成就的獎勵送一本「量子艙手冊」（原版寫好的書），說明蓋法與常見問題。都是資料檔，不加存檔欄位。」
   - 未選：「只有成就步驟」、「第一次放控制器時送指引」（會新增玩家資料欄位）。
4. 題目（多選）：「查看結果要包含哪些內容？（可以多選。「這座是原艙還是投影、等級、有沒有電、是否啟用、結構是否完整、比較器狀態」一定會有；不顯示座標、UUID 與其他玩家的名字。）」
   - 選：「能不能出發、原因與下一步（建議）」、「投影艙的原艙狀態（建議）」、「所在宇宙代號（建議）」。
   - 未選：「管理員詳情」（op 看得到 UUID、旅程階段等診斷資訊）。

## spec 審查與修訂（2026-12-18）
- spec：`docs/superpowers/specs/2026-12-18-g1-chamber-status-design.md`。
- v0.1 → 一席審查（opus）：Needs fixes，C0／I6／M15。重點：
  - I-1：原因順序宣稱照協調器，實際不一致，也漏了重試記號、身分不符、被系統拒絕、永久封存；
  - I-3：右鍵路徑沒接住的例外會讓伺服器 crash（javap 核實）；
  - I-4：字句延到 plan，違反第 2 題題目裡「最後字句寫在 spec」的承諾；
  - I-5：手冊書名用 `set_book_cover` 不能翻譯。
- v0.2 全數處理：
  - 第 4.3 節改成玩家順序；
  - 新增例外處理；
  - zh_tw 最後字句寫進附錄 A；
  - 書名改用可翻譯的 `custom_name`；
  - 第 13 節補到 18 點。
- v0.2 → 同一席窄範圍複審：原 21 項都處理到位，另有 9 個新問題，C0／I0／M9。重點：
  - N-1：原艙的重試記號關門清不掉，下一步寫錯；
  - N-7：「補齊外殼與艙門」修不好艙門混用。
- v0.3 全數處理，第 13 節共 22 點。
- 審查報告在 `.superpowers/sdd/2026-12-18-g1-chamber-status/`（不進 git）。

## spec 確認（2026-12-18 10:1x，AskUserQuestion，題目與選項由 controller 撰寫）
- 題目：「G1 spec v0.3 可以採用嗎？（一席審查與窄範圍複審的 30 項意見都已處理。全文在 docs/superpowers/specs/2026-12-18-g1-chamber-status-design.md：第 13 節是我自己決定的 22 點，附錄 A 是全部中文字句。重點決定：① 只認主手望遠鏡，右鍵 1 秒內只送一次報告，指令每次都回；② 「出發」行用玩家順序，最多列 3 個原因，只差進艙、喝藥、關門時寫「可以出發，還差…」；③ 投影艙的原艙沒載入時不去載入，只顯示最後記錄；④ 「量子艙入門」分頁通常在拿到合金時出現，舊世界背包已有合金的玩家下次登入就拿到手冊；手冊只給一次；⑤ 英文字句由 plan 翻譯。）」
- 選：「確認，照 v0.3 寫 plan（建議）」——「spec 定為 v1.0（內容和 v0.3 相同），接著寫 plan；plan 經一席審查後再開始實作。實作、合併與發行前仍會再問你。」
- 未選：「有要改的地方」。
- 選項附的兩份報告範例（投影艙原艙沒電、原艙空艙門開著）照附錄 A 的字句。

## 寫 plan 前的事實收集與兩題裁示（2026-12-18 11:0x）
- 唯讀子代理收集寫 plan 用的事實（`.superpowers/sdd/2026-12-18-g1-chamber-status/plan-facts.md`，不進 git）。有兩點和 spec 不合，回報使用者：
  1. 投影艙的 V06、V07 要配置平行宇宙，放不進 default run：default run 的 boundary oracle 要求整輪前後 catalog 與世界清單不變（`M4GameTestBoundaryProbe.java:81-91`）。
  2. 附錄 A.3「艙門混用」的下一步做不到：
     - 開著的艙門外框是空的（`QuantumBulkheadBlock.java:137-143`），準星瞄不到、挖不到；
     - 結構無效時，控制器與艙門都不切換門；
     - 新放的門一定是關的。
- AskUserQuestion 2 題（題目與選項由 controller 撰寫），都選建議項：
  1. 題目：「spec 寫新測試都放在 default GameTest run，但兩個投影艙的測試（V06：原艙沒載入時不去載入；V07：原艙沒電時的報告）需要配置平行宇宙，而 default run 要求整輪前後宇宙清單不變，放不進去。這兩個測試要放哪裡？（原艙的其他測試照舊放 default run。）」
     - 選：「放 M5 run（建議）」——「M5 run 每次 push 都會跑（Windows 與 Ubuntu），不算新增 CI 段；M10 的測試類別就放在那裡。現成的「原艙沒載入」測試場景能不能在 M5 run 直接用還沒核；plan 開頭核，不行就改放 M7 段並告訴你。」
     - 未選：「放既有的 M7 段」。
  2. 題目：「你確認過的字句裡，「艙門混用」（整面門有的開、有的關）的下一步是「先讓這座艙斷電，把開著的艙門挖下再放回去」。讀碼發現這做不到：開著的艙門沒有外框，準星瞄不到、挖不到；結構不對時，點控制器、點艙門也不會切換門。玩家端沒有修法，只剩管理員用指令。這一句要怎麼改？（這種情況很少見，通常是門的交易故障留下的。）」
     - 選：「改成請管理員處理（建議）」——「下一步改成「這座艙的艙門有的開、有的關，玩家無法自己修好，請管理員處理。」。不改任何規則。」
     - 未選：「不顯示下一步」。
- 這兩點由 plan 的讀碼勘誤記下，F1 寫進 spec 文末修訂。

## plan 審查與確認（2026-12-18）
- plan：`docs/superpowers/plans/2026-12-18-g1-chamber-status.md`。
- 審查經過：
  - v0.1 → 一席審查（opus）：Needs fixes，C1／I4／M20。重點：
    - C-1：V06／V07 放 M5 run，卻沒寫 M5 run 的規則：gates.ps1 類別白名單、begin／complete 與增量、原生 checkpoint；
    - I-1：原版的暫時票會讓「票數不變」假紅；
    - I-3：「登記並供電」在非就緒狀態登記不了；
    - I-4：讀取的來源對照有缺口。
  - v0.2：
    - R1 拆成 R1a、R1b；
    - 負控減到 4 項（只守核心分支）；
    - 身分規則照協調器；
    - 補兩句沒有大小的字句。
  - v0.2 → 同一席窄範圍複審：C0／I1／M4。N-1：原生 checkpoint 的 test 在 Ubuntu 也會跑，不會略過。
  - v0.3 全數處理。
- 確認（11:1x，AskUserQuestion，題目與選項由 controller 撰寫，2 題都選建議項）：
  1. 題目：「spec 附錄 A 的「這座」行沒有涵蓋兩種情況，要補兩句字句，都是 spec 原句拿掉大小、不加新資訊：
     ① 原艙的身分和登記不符（例如創造模式中鍵複製帶資料的控制器）時沒有可用的大小：「這座：原艙，在原本世界」，「出發」行寫「還不行：控制器的身分和登記不符」。
     ② 投影艙同一位置有兩筆投影紀錄、讀不到等級時：「這座：投影艙，在 U-3」。
     另外我自己決定：結構同時有「艙門混用」與其他缺項時，下一步也寫「…玩家無法自己修好，請管理員處理。」（補齊外殼也修不好混用）。這些可以嗎？」
     - 選：「可以（建議）」——「照這兩句與這個決定實作；F1 寫進 spec 文末修訂，附這題的原文。」
     - 未選：「我要改字句」。
  2. 題目：「G1 plan v0.3 可以開始實作嗎？（一席審查與窄範圍複審共 30 項都已處理。全文在 docs/superpowers/plans/2026-12-18-g1-chamber-status.md。分六片：D1 資料檔與字句 → C1 組報告 → R1a 原艙讀取與指令 → R1b 投影艙的原艙行 → R2 望遠鏡入口 → F1 文件與發行。要知道的兩點：① 投影艙的兩個測試放 M5 run，要把新類別加進本機驗證腳本 gates.ps1 的 M5 類別清單（M10 的前例；不是新增 CI 段、不改 build.yml）；② 現成的「原艙沒載入」測試場景只在 Windows 跑過，放進 M5 run 會第一次在擋合併的 Ubuntu 上跑；R1b 開工時先核，不行就改放 M7 段並告訴你。實作照上一個任務的做法：子代理實作、每片審查、我審過才 commit；合併與發行前仍會再問你。）」
     - 選：「可以，開始實作（建議）」——「從 D1 開始依序做；每片結案記在 note，全部做完、重型 CI 綠了再問你版本、合併與發行。」
     - 未選：「先不要實作」。

## 使用者指示：難題另派 Fable 子代理（2026-12-18 11:2x）
- 原文：「還有其他複雜問題疑難雜症給單獨fable子代理審查」
- controller 的做法：派 `model: fable` 的唯讀子代理，只給程式與問題，不給 controller 的結論。這一席是額外的，不取代原本的審查席。

## Fable 獨立審查 1（2026-12-18，基準 `3396f864`，只讀碼與 javap）
- 題一，R1b 的測試場景：兩個候選都不用，改用三個零件：`newCollapse` 產生宇宙、`RemoteOrigin` 當遠處原艙、手寫 COMPLETE 投影。三個零件都已在兩個平台的 M5 run 每次 push 跑。不用 `HomeEntry` 的理由：它會把 M5 run 共用的 catalog 中途升成 schema 2，也沒在 Linux 跑過。plan 確認時說的「不行就改放 M7 段」不需要了。
- 題二，查看不改世界：
  - 右鍵路徑沒接住的例外實際上不會 crash，只記一則 FATAL、玩家沒有回覆；設計不變。
  - 補四點寫法：try 包住節流；指令的 raycast 遇到沒載入的區塊就停；block entity 不用 `world.getBlockEntity`；更正勘誤第 9 點。
- controller 採用，寫成 plan v0.4 讀碼勘誤第 20～28 點。V06、V07 合成一案、直接呼叫 `ChamberStatusService.report`，也是 controller 的決定。
- 另記：Ubuntu M5 步驟最近 5 次是 8 分 46 秒～11 分 40 秒，上限 15 分；同一個 SHA 跑兩次相差近 3 分。放寬時限要先問使用者，目前不動。

## D1 結案（2026-12-18）
- 改動：
  - zh_tw、en_us 各加 117 個 key（status 100、成就 8、手冊 9）；
  - 4 個指引成就（`announce_to_chat` false、`show_toast` true）與手冊戰利品表；
  - 測試：`G1LangTest` 3 案、`G1GuideGameTests` 3 案。
- 字句：zh_tw 照 spec 附錄 A，加勘誤第 2、14 點的三句；en_us 照附錄 B。手冊每頁的行數：zh_tw 6～9、en_us 10～13（en_us 第 4、8 頁剛好 13 行，之後不能再加字）。
- Tier 1：
  - `gradlew test`：1596 案、0 失敗、12 skipped（沒追查是哪些）；
  - `gates.ps1 -Mode GameTest -Label d1-default`：PASS，222 案、0 失敗；
  - JAR 檢查：PASS。
- 審查一席（sonnet）：規格 ✅、品質核可，Minor 3 條：
  - 第 1 條：controller 刪掉 `G1LangTest` 綁死清單的 2 案，重跑該類別，3 案全過；
  - 第 2 條：JAR 檢查指令的寫法改成勘誤第 27 點；
  - 第 3 條：第 2、3 步成就沒有觸發的行為測試，列進 F1 的人工 smoke。
- 遺留：`ci-results-check.ps1` 的 default 下限沒調。多了 3 案，下限只會少算，不會誤紅。

## C1 結案（2026-12-18）
- 改動：`P/status/ChamberStatusSnapshot`（快照，不含座標、UUID、名字）、`ChamberStatusReport.compose`（純函式，spec 4.1～4.4）；JUnit `ChamberStatusReportTest` 50 案（V01、V02、key 都在兩份 lang）。
- Tier 1：`gradlew test` 1644 案、0 失敗、12 skipped（既有的 `PosixPlayerCheckpoint*Test`），controller 讀 XML 核過。
- 審查一席（sonnet）：規格 ✅、品質核可，Minor 3 條：
  - 第 1 條：快照加不變式，結構「不完整」時缺項不能是空的；違反時丟例外，由上層改送「無法讀取」。已修，不另複審（Minor）。
  - 第 2 條：投影艙的原艙沒載入時，旅程中也附「關門出發時會先檢查原艙」，這是 spec 4.2 第 8 點的字面。F1 問使用者要不要改 spec。
  - 第 3 條：走廊入口艙、認不出的艙的快照怎麼填，連同 `CONTROLLER_MISSING` 歸到外殼，寫進 R1a 的 brief。

## R1a 結案（2026-12-18）
- 改動：
  - `P/status/` 的讀取（只讀已載入的 chunk 與快取，方塊與 block entity 直接從 chunk 讀）、`ChamberStatusService.report`（整段接住例外，讀不到時回一行紅字）、指令與 `StatusRaycast`（遇到沒載入的區塊就停）；
  - 純讀方法 `overlappingStandard`、`lastCategory`、`UniverseCodeLookup.codeOf`；
  - 測試：`G1StatusGameTests` 8 案。
- controller 採用實作者三個和 brief 字面不同的決定，F1 寫進 spec 修訂：
  - 原版世界的控制器資料不是原艙時，算身分不符（協調器 `:114` 一律判無效）；
  - 登記檔讀不到時，只顯示沒有大小的原艙句；
  - 方塊改從 chunk 直接讀。
- Tier 1（修正第 1 輪之後，controller 讀 XML 核過）：`gradlew test` 1648 案、0 失敗；`r1a-default-fix1` PASS，230 案、0 失敗；JAR 檢查 PASS。
- 兩席審查（opus）：規格 ✅ Minor 6、技術核可 Minor 3。修正第 1 輪做了三項：
  - V04 補回 spec 的「`DepartureRootCheck` 票數是 0」；
  - 讀不到時的錯誤行改紅字；
  - V04 比對完整報告，順便驗到「電用快取」。
  - 其餘 Minor 交給 R1b 或 F1。
- NC2：拿掉 try／catch 之後，230 案只有 `status_command_survives_reader_failure` 變紅；還原後 PASS。`-Batch` 只給 M6／M4 選門用，所以兩次都跑整套 default。
- 遺留：「本體有區塊沒載入」與「射線停在沒載入的區塊」這兩個分支沒有自動測試，只靠兩席讀碼核過。

## R1b Step0（2026-12-18 12:5x，controller，唯讀）
- 讀碼勘誤第 20、21 點引用的位置，在 HEAD `31c1cc27` 全部相符：`newCollapse`、`openOrigin`、`RemoteOrigin`、`forceProjectionChunks`、`completeProjection`、`awaitConvergedThenComplete`、`$M5RunClasses`。
- 已用掉的遠處座標只有 (30003,100,30003) 與 (30203,100,30203)，30403 沒人用。
- fixture 照勘誤第 20、21 點；不需要 M7 段 fallback。

## R1b 結案（2026-12-18）
- 改動：
  - 讀取認得平行宇宙裡的投影艙：大小用 `projectionTier`、地方用宇宙短代號，`codeOf` 的例外接住後寫「平行宇宙」；
  - 原艙行照四步判斷；原艙沒載入時只查詢 `getWorldChunk`、用登記紀錄的最後記錄；
  - `HomeEndpointAuthority.rootChunksLoaded`：`checkRoot` 改用它判斷，行為等價（controller 讀 diff、技術席 javap 核過）；
  - 測試：`G1ProjectionStatusGameTests`（M5 run，一案先 V07 再 V06）、`StatusMappingTest` +2；`gates.ps1` 的 `$M5RunClasses` 與 README 類別清單。
- Tier 1（controller 讀證據核過）：`gradlew test` 1650 案、0 失敗；`r1b-m5-fix1` PASS，115 案、0 失敗，本案 1.6 秒、M5 suite 約 5 分鐘；`r1b-default` PASS，230 案；JAR 檢查 PASS。
- 兩席審查（opus）：規格 ✅ Minor 2、技術核可 Minor 3。修正第 1 輪：V07 加前提「查看前沒有出發被拒紀錄」。乙 2 延伸到 `checkRoot` 回 DESTROYED，列進 F1 的 spec 修訂。
- NC1：讀取改成先記下載入狀態、再偷呼叫 `DepartureRootCheck.check`，報告字句不變。結果 115 案只有本案紅，紅在 V06 的「`DepartureRootCheck` 票數應該是 0（before=0 after=1）」；還原後 PASS。
- 遺留：認不出的艙、還在 PENDING 的投影沒有讀取的 GameTest。

## 實作期間的四題裁示（2026-12-18 14:5x，AskUserQuestion，題目與選項由 controller 撰寫，4 題都選建議項）
1. 題目：「G1 望遠鏡查看的防連點：原版按住右鍵時，大約每 0.2 秒會重送一次右鍵。照 spec「1 秒內只送一次」的字面，現在的做法是按住不放時每秒送一份報告（每份 5～7 行），會一直洗版。要改成哪一種？」
   - 選：「按住只送一份（建議）」——「被擋下的右鍵也重新計時：按住不放只會收到第一份，放開 1 秒以上再點才會收到下一份。仍符合「1 秒內只送一次」。要改一行程式與 V08 測試。」
   - 未選：「維持每秒一份」。
2. 題目：「G1 報告的「下一步」字句：控制器身分和登記不符、登記檔讀不到、投影艙身分無法確認、原艙身分對不上，這四種情況現在都寫「請管理員查看伺服器 log。」。但身分不符時，協調器其實不會寫 log，管理員可能查不到東西。要怎麼處理？」
   - 選：「改成「請管理員處理。」（建議）」——「四種情況共用一句，不指向 log。只改中英文各一句字句，不加新 key；寫進 spec 修訂。」
   - 未選：「維持原句」。
3. 題目：「G1 投影艙報告最後的註記「註：關門出發時會先檢查原艙（最多約 10 秒）。」：spec 寫「原艙沒載入就加這行」，所以連「旅程進行中」「通道開著」「已封存」「另一端忙碌」時也會出現，讀起來不順。要怎麼處理？」
   - 選：「這四種情況不顯示（建議）」——「「出發」行是旅程中、通道開著、已封存、另一端忙碌時，不加這行註記；其他情況照舊。改一處判斷與測試，寫進 spec 修訂。」
   - 未選：「維持照 spec 字面」。
4. 題目：「G1 做完、重型 CI 綠了之後的版本號？（合併 main、打 tag、發 Release 到時候仍會給終稿再問你。）」
   - 選：「1.3.0（建議）」——「新增玩家看得到的功能（狀態查詢、望遠鏡、新手指引），照前兩次（1.1.0、1.2.0）升次版本號；CHANGELOG 寫新段。」
   - 未選：「1.2.1」。
- controller 的讀法：第 2 題只改 `advice.admin` 這一句。永久封存那一行、投影艙結構的下一步，也有「請管理員查看伺服器 log」，但不在題目範圍內，維持原樣。

## R2 結案（2026-12-18）
- 改動：
  - 控制器加 `onUseWithItem`：主手拿望遠鏡、不蹲下時查看，回 SUCCESS、門不動，其他情況照舊交給 `onUse`；經 `ChamberStatusPort` 呼叫，chamber 套件不 import status。
  - `StatusClickThrottle`：按住右鍵只送一份（第 1 題裁示）；離線與停服清除。
  - port 的實作在最外層再接住一次例外（含節流）。
  - 測試：`G1SpyglassGameTests` 9 案、`StatusClickThrottleTest` 3 案。
- 另一個 commit `8b52274c`：第 2、3 題裁示的字句與註記調整。
- Tier 1（修正第 1 輪之後，controller 讀證據、看 diff 核過）：`gradlew test` 1654 案、0 失敗；`r2-default-fix1` PASS，239 案、0 失敗；JAR 檢查 PASS。
- 兩席審查（opus）：規格 ✅ Minor 3、技術核可 Minor 5。修正第 1 輪：節流照第 1 題改、V12 補 tick 守門、一處說明改正。其餘列進 F1。
- NC5（`onUseWithItem` 一律交給原本的右鍵）：239 案中 5 案紅，都是望遠鏡案（含 V04、V12）。
- NC8（兩層 try／catch 都拿掉）：2 案紅，是兩條路徑的「讀不到」案。
- 還原後 PASS，239 案、0 失敗。
- 遺留：觸及距離、出生點保護、恢復凍結這三種網路層情況沒有自動測試；望遠鏡不舉起來只能靠人工 smoke。

## F1 進度（2026-12-18）
- 版本 1.3.0（第 4 題裁示）：`gradle.properties`、CHANGELOG 1.3.0 段。
- README 新增「G1 查看艙的狀態與新手指引」一節；spec 文末加實作後修訂 R-1～R-19，其中 R-4、R-7～R-10、R-14、R-15 待使用者確認。AGENTS 入口已更新。
- 文件審查一席（sonnet）：核可，Minor 7 條，controller 全數照改。
- 使用者另外提的世界觀，照指示「先記錄就好」，存在 `docs/worldview/2026-12-18-user-worldview-notes.md`。

## 人工 smoke（2026-12-18 15:3x，AskUserQuestion，題目與選項由 controller 撰寫）
- 題目：「G1（1.3.0）的人工 smoke 要怎麼做？項目有四個：① 新世界拿到合金，跳出「量子艙入門」通知並拿到手冊，中英文各翻一次；② 放控制器、喝藥各跳一次通知；③ 拿望遠鏡右鍵原艙控制器看到報告，再讓原艙斷電、右鍵投影艙控制器，報告寫原艙沒有供電；④ 看著控制器打 /quantumchamber status，報告和右鍵相同。另外會加看兩件自動測試驗不到的事：按住望遠鏡右鍵只出一份報告，以及望遠鏡不會舉起來。重型 CI 剛觸發，正在跑。」
- 選項：「Claude 代操作（建議）」、「我自己做」、「這次不做」。
- 使用者打字回答：「等到下午4:20再開始做，這期間你可以做其他事」。
- controller 的讀法：16:20 起由 Claude 代操作；在那之前使用者還要用電腦，不送任何鍵鼠輸入。清單在 `docs/manual-acceptance/2026-12-18-g1-manual-smoke.md`。
- 結果（16:21～16:39，Claude 代操作）：9 項全部 PASS，沒有發現 bug；紀錄與證據位置在 smoke 清單。controller 抽看 S5、S7、S8 三張截圖，和回報一致。觀察：中文手冊第 2、7 頁的數字自成一行（不超出頁面，只是版面零碎）。

## 整合裁示（2026-12-18 17:3x，AskUserQuestion，題目與選項由 controller 撰寫，4 題都選建議項）
1. 題目：「G1（狀態查詢＋新手指引）全部完成：重型 CI 13 個 job 全綠（run 50248970550，commit 994b885c）、一般 CI 綠、人工 smoke 9 項 PASS。發布 1.3.0 的終稿：① main 以 --ff-only 從 afb1e1b 前進到 G1 分支目前的 f6ef1e24 並 push；② 在 994b885c 建 annotated tag v1.3.0 並 push（升版 commit 7aa5a81e 和它同一次 push，CI 都跑在 994b885c，程式完全相同）；③ 發 GitHub Release v1.3.0（Latest），附 CI run 50248971144 建出的 quantumchamber-1.3.0.jar，說明用 CHANGELOG 1.3.0 段加英文摘要；④ 整合紀錄寫進 note，再把 main 快轉到那份紀錄。要照這份終稿發布嗎？」
   - 選：「照終稿發布（建議）」——「依序做①～④；push 前先核時間。main 與 tag 的 push 只跑一般檢查，結果記進整合紀錄。」
   - 未選：「先不要發布」。
2. 題目：「G1 spec 文末有 5 條「玩家看得到、但原本 spec 沒寫清楚」的補充，都只在罕見情況出現，實作已經這樣做、兩席審查都同意：① 打指令查看時，射線遇到沒載入的區塊就停、當沒對準（只有觸及距離被模組或指令調大時才有差別）；② 控制器身分和登記不符時，供電行不顯示「啟用」；③ 登記檔讀不到時，「這座」行不寫大小，也不判斷身分、停用、重疊；④ 原本世界裡的控制器資料不是原艙時（例如管理員把投影艙的控制器連資料複製過來）算「身分不符」，因為協調器永遠不會登記它；⑤ 原艙檢查讀到「已拆除」時，出發行寫「原艙已拆除，這座投影艙不能再出發」。另外請你知悉一條限制：在出生點保護範圍內，非管理員拿望遠鏡右鍵沒有報告（原版不讓非管理員在那裡互動），打指令仍可以。同意嗎？」
   - 選：「同意這 5 條（建議）」——「spec 文末的 R-4、R-7～R-10 改標「使用者已同意」，附這題原文；出生點保護的限制照現在寫在 README 已知限制。」
   - 未選：「我要改其中幾條」。
3. 題目：「G1 有 2 條測試驗收比 spec 字面窄，要不要同意？① 「查看不取票」：原版讀方塊時會自動加一種下一個 tick 就到期的暫時票，「新增 0 張票」會假紅，所以改成「排除這種暫時票之後各類票不變、區塊載入狀態不變」；「原艙檢查票是 0」照舊驗，負控證明它抓得到偷載入。② 投影艙的兩個測試（原艙沒電、原艙沒載入）放在 M5 run、合成一案，直接呼叫查看功能、不經指令或望遠鏡（兩個入口另有測試）；放 M5 run 是你 11:0x 的裁示，合成一案是為了 Ubuntu 15 分鐘上限的餘裕。」
   - 選：「同意這個範圍（建議）」——「spec 文末的 R-14、R-15 改標「使用者已同意」，附這題原文。」
   - 未選：「要補測試」。
4. 題目：「G1 工作樹 .worktrees/g1-chamber-status 在整合紀錄併進 main 之後退役，分支 codex/g1-chamber-status 保留；工作樹裡的 smoke 世界 G1-smoke 一併刪除（截圖與 log 在 repo 外 QC-acceptance-evidence\2026-12-18-g1 保留）。照前幾次，退役結果由下一個任務的 Step0 記錄。可以嗎？」
   - 選：「退役，分支保留（建議）」——「整合紀錄併進 main 之後刪工作樹（含 G1-smoke 世界），本機與 origin 的分支都留著。」
   - 未選：「先保留工作樹」。
- 這些授權只用這一次，不外推為其他 main 前進、tag 或刪除的授權（controller 的讀法，比照前幾次）。
