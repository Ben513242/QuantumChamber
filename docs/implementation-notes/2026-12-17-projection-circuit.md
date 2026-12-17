# 投影艙複製紅石電路＋A 沒電時投影艙不能出發

- 使用者裁示原文：G2 note `docs/implementation-notes/2026-12-17-g2-exploration-log.md` 的「下一個任務的裁示：投影艙複製紅石電路」（4 題）與「下一個任務的追加裁示：A 沒電時的出發規則」（1 題）。本 note 不改寫，只引用。
- spec：`docs/superpowers/specs/2026-12-17-projection-circuit-design.md`。

## 最新：整合與發布 1.2.0（2026-12-17）
- 使用者 22:1x 四題都選建議項，原文在下方「整合裁示」節：照終稿發布、同意 V03／V04 的範圍、同意三條規則補充、整合後退役工作樹。
- main：以 `--ff-only` 從 `8c0ec13` 前進到 `6c966ba`（22:23 push），再前進到這份整合紀錄。
- tag：annotated tag `v1.2.0`（物件 `fc4bcaf`）的 peeled 是 `5c275f3`（升版 commit），22:23 push。
- GitHub Release：https://github.com/Ben513242/QuantumChamber/releases/tag/v1.2.0（Latest，不是 draft 或 prerelease）。
  - 附檔 `quantumchamber-1.2.0.jar`：從 run 50063471317 的 artifact `quantumchamber-jars` 取出，1,729,741 bytes，SHA-256 `6B7EA84A2AD72EF8D9482FBE47E94A2FAEFD3CFBCAD0140206A0035EDF4B27F2`。
  - 說明：CHANGELOG 1.2.0 段的內容加英文摘要。
- 發布前的證據：
  - 重型 CI run 50056484885（`940a817`）13 個 job 全 success；
  - `5c275f3` 的 push CI run 50063471317 success；
  - 人工 smoke S1～S6 PASS。
- main（run 50074963721）與 tag（run 50075026581）的 push CI：兩輪都 success（`build`、`windows-native`；五個重型 job 照 CI 精簡規則 skipped）。這份整合紀錄只改文件，push 不跑 CI。
- 工作樹 `.worktrees/projection-circuit`：在這份整合紀錄併進 main 之後退役，分支 `codex/projection-circuit` 保留；退役結果由下一個任務記錄。

## Step0（2026-12-17）

### 開工
- 14:48 新對話接手。交接檔 `docs/handoffs/2026-12-17-projection-circuit-handoff.md`（`2118c1b`）。
- 工作樹 `.worktrees/projection-circuit`，分支 `codex/projection-circuit`，從 main `8c0ec13` 開出；本機與 origin 都是 `2118c1b`。

### G2 工作樹退役紀錄（前一個對話 14:4x 執行，交接檔第 2 節）
- 執行經過（交接檔原文的摘要）：
  - `git worktree remove` 因 Filename too long 失敗，改用 `Remove-Item -LiteralPath '\\?\…'` 刪內容；
  - 空目錄被 shell 的工作目錄鎖住，`Set-Location` 到主 checkout 之後刪除，再 `git worktree prune`；
  - 工作樹裡的 smoke 世界 G2-smoke 一併刪除（使用者 1.1.0 終稿裁示同意），截圖在 repo 外保留。
- 本對話 14:48 讀回：
  - `git worktree list` 只剩主 checkout（`8c0ec13`）、W10 producer（`a2d2b40`）與本工作樹；
  - `.worktrees/` 下只有 `m6-w10-m5-producer` 與 `projection-circuit`；
  - 分支 `codex/g2-exploration-log` 本機與 origin 都是 `8c0ec13`。
  - main 與 origin/main 都是 `8c0ec13`；tag `v1.1.0` 物件 `42a1bb9`、peeled `d9c291b`。

### main 與 tag `v1.1.0` 的 CI 讀回
- 兩輪都是 `d9c291b`、attempt 1、結論 success（15:13 讀回）：
  - run 49993483309（main push，14:36:57～15:00:48）：`build` success、`windows-native` success；
  - run 49993486560（tag `v1.1.0` push，14:36:58～15:12:37）：`build` success、`windows-native` success。
- 兩輪的五個重型 job（`m6-native`、`m7-validation`、`m7-home-native`、`m7-home-native-aggregate`、`cross-restart-native`）都是 skipped，符合 CI 精簡裁示：main 與 tag 的 push 只跑一般檢查。

### 只改文件的 commit 沒有觸發 CI
- `gh run list --commit` 查 `8c0ec13`（G2 整合紀錄）與 `2118c1b`（交接檔）：都是 0 筆。
- 最近的 run 依序是 49993486560（tag `v1.1.0`）、49993483309（main），都是 `d9c291b`。

## 設計裁示（2026-12-17 14:59，brainstorming，AskUserQuestion，題目與選項由 controller 撰寫，3 題都選建議項）

controller 先讀了程式與 README 的現行段落：
- `ProjectionWriter` 寫固定模板、不讀來源世界；
- 從投影出發不看 A（`SuperpositionSessionManager:543-544`）；
- 寫投影的那一刻出發艙一定已載入而且有電（PREPARE 閘門，`CollapseService:1090-1110`）；
- M7 的 START_CHECK 票與 B 的重試記號還在。

1. 題目：「連續穿越時（從投影艙 B 出發到下一個宇宙），新投影艙的紅石電路要從哪一座艙複製？第一趟從原艙 A 出發時兩者相同，只有從投影艙再出發時才有差別。」
   - 選：「從出發的那座艙複製（建議）」——「從 A 出發就複製 A；從 B 出發就複製 B 外圍的電路（B 的電路本來就是從 A 複製來的，你在 B 改過的也會帶走）。寫投影的那一刻，出發的那座艙一定已載入而且有電（現行規則：它沒電時準備會停下來），所以一定讀得到，到達時投影艙一定有電。」
   - 未選：「一律從原艙 A 複製」——「不管從哪一站出發，都複製 A 當下的電路；你在 B 改的不會帶走。代價：寫投影時要再暫時載入一次 A（出發檢查之外再一次），目的地準備變慢；A 在這段期間被關掉時，複製到的拉桿是關的，到達時投影艙沒電。」
2. 題目：「從投影艙出發時要先檢查原艙 A（你 13:2x 選的新規則）。A 要符合哪些條件才放行？」
   - 選：「和點回家門時一樣（建議）」——「A 有電、已啟用、結構完整、沒被拆除，四項都要。等於「回家門點得了，才出發得了」，規則只有一條好記。被拒時提示原因（沒有供電／已停用／結構不完整），之後要親手開關一次門才會再檢查（同 M7）。」
   - 未選：「只看電與啟用」——「照字面：A 有電、已啟用就放行。A 結構不完整（例如正在改建、少一格牆）時照樣能出發，只有回家門會鎖住。」
3. 題目：「複製到投影艙的方塊和一般方塊一樣，挖掉會掉落，所以每到一個新宇宙，電路材料就多一份。支撐方塊（紅石粉底下、拉桿貼著的那一格）要怎麼寫？」
   - 選：「元件照原樣，支撐寫成石頭（建議）」——「拉桿、紅石粉、紅石塊等元件照原樣複製（多一份的價值不高）。支撐方塊一律寫成石頭，避免拿鑽石磚之類的貴重方塊當支撐來刷；泥土、草當支撐時也換成石頭，電路照樣接得上。代價：支撐的外觀和原艙不同；拿玻璃、半磚當支撐的特殊電路，換成石頭之後可能多導電。」
   - 未選：「元件與支撐都照原樣」——「外觀和原艙完全一樣。代價：用貴重方塊當支撐時，每到一個新宇宙就多一份。」
   - 未選：「複製的方塊挖了不掉落」——「完全不會多出物品。代價：存檔要另外記住每一格複製的位置（新增存檔資料，屬於要另外同意的存檔格式變更），改動大。」

controller 讀法：
- 第 1 題的「出發的那座艙」：舊候選列是原艙 A，M8 列是當站。
- 第 3 題的「支撐」：元件的附著格（spec 3.5）。支撐本身是元件時照元件複製，不換成石頭。
- [R2] 的「泥土、草不複製」與第 3 題一致：泥土、草不會照原樣出現，當支撐時寫成石頭。

## spec 審查與修訂（2026-12-17）
- v0.1 起草（15:1x）。同時派兩個唯讀子代理：
  - 盤點受影響的既有測試：結果寫進 spec 第 9 節；
  - 一席 spec 審查：C0／I4／M10。
- 審查的四項 Important：
  - I-1：M7 出發等待的部件已在 `8594a68` 刪除，v0.1 誤寫成「機制還在」；
  - I-2：受理改成非同步之後，M9 的被拒提示會消失；
  - I-3：「寫入不通知鄰格」不正確，元件先於支撐寫入會掉落成物品；
  - I-4：取代條文漏列。
- controller 的決定（v0.2）：
  - D-10：A 已載入時在 `startHome` 當場判定、同步出發；A 沒載入時只取一張新類別的載入票，載入後由協調器下一次呼叫同步判定。不恢復 M7 的非同步受理，所以 M8 的入場流程與 M9 的被拒提示都不變；盤點列出的約 40 處「出發後同一步 checked ARMING」斷言，只要出發時 A 有電且已載入就不受影響。
  - D-9：重試記號只在 A 判定不合格、或載入逾時而 B 仍在要求時設。
  - D-11：支撐先寫、依附的元件後寫；支撐沒寫成時元件也不寫；目的地不可破壞的格不寫。
  - 其他 Minor 全數接受，對照表在 spec 文末。
- v0.2 送同一席窄範圍複審：C0／I2／M11。
  - I-1：核 A 排在看艙忙碌之前、判定後一律釋放票，會讓 A 反覆載入、卸載；
  - I-2：直接送的提示會被 Controller 的「條件已齊，等待啟動。」蓋掉。
- v0.3 全數處理：
  - 先看艙忙碌；
  - 以一段連續的要求為單位的「等待段」，A 判定 READY 之後被 M9 原因擋下時保留票；
  - A 檢查的同步原因新增為 `StartRejection` 類別、走 M9 管道（D-13）。
- `d7f4d22` push（15:33，只改文件）。

## spec 確認（2026-12-17 15:34，AskUserQuestion，題目與選項由 controller 撰寫）
- 題目：「spec v0.3（投影艙複製紅石電路＋A 沒電時投影艙不能出發）已經過兩輪審查，請確認能不能照它寫 plan。右側是重點與 controller 替你做的 10 項決定；完整檔在 docs/superpowers/specs/2026-12-17-projection-circuit-design.md。」
  - 預覽列出的 10 項決定就是 spec 第 12 節。
- 選：「確認，照 v0.3 寫 plan（建議）」——「spec 定為 v1.0，接著寫 plan、派一席審查，審查後才開始實作。右側 10 項決定都照 spec。」
- 未選：「先不寫 plan，我要改」。
- 結果：spec 定為 v1.0（內容同 v0.3），開始寫 plan。

## plan 審查與 V06 的層（2026-12-17）
- plan v0.1 經一席審查：C0／I12／M14，全數接受，改成 v0.2。對照表在 plan 文末。
- 審查指出 spec V06（連續穿越時從 B 複製）寫在 M5 層，但「從投影艙出發」的完整旅程只有 M7 段的測試基礎設施做得到。這會改到使用者確認過的驗收表，所以先問。
- 15:59 AskUserQuestion（題目與選項由 controller 撰寫）：
  - 題目：「spec 驗收 V06（連續穿越時，新投影艙 C 的電路是從出發的投影艙 B 複製來的）原本寫在 M5 run（Windows 與 Ubuntu 的一般 push CI 都會跑）。但「從投影艙出發」的完整旅程只有 M7 段的測試基礎設施做得到，M7 段只在 Windows、合併前的重型 CI 跑。要怎麼處理？（屬於改動你確認過的驗收表，所以先問你）」
  - 選：「改在 M7 段＋補 JUnit（建議）」——「端到端放進既有的 M7 ExploreTrip 案（B→C 完整旅程）：從 B 出發前改 B 的電路，到 C 後確認 C 是改過的。另加 JUnit 驗「從投影出發時，複製來源是 B 的世界」，這部分每次 push 都在兩個平台跑。端到端只在 Windows 與合併前的重型 CI 跑。」
  - 未選：「維持在 M5 run」——「在 M5 run 新建一套「從投影艙出發」的旅程 fixture，兩個平台的一般 push CI 都跑。代價：要搬移或重寫走廊、選門等測試基礎設施，工作量大，也會拉長 M5 run 的時間。」
- F1 在 spec 文末加修訂記這一題。
- plan v0.2 `ed02eab` push（16:02）。

## plan Step0（2026-12-17 16:1x，唯讀子代理盤點，controller 核對）
- 行號：plan 審查已逐一核過（`DestinationPreparer:258-264`、`:288`、`:461-470`，`SSM.startHome:567-570`，`StartRejection:28` 等），沒有偏差。
- 推論：plan 審查以 javap 核過，`onBlockAdded` 一定被呼叫、紅石粉通知到外擴 2 格、預載 min 側 −3／max 側 +4、load-sync 在 END_SERVER_TICK。
- 原艙電源的位置：
  - 多數 fixture 在 Controller 正上方 (3,7,0)：`M5GameTestSupport:584`、`M5CollapseFixture:213`、`ChamberGameTestBuilder:105`；
  - 其他在 Controller 前方 (3,6,−1)：`M2CorridorGameTests:2552-2556`、`M7HomePassageSupport:684`。
  - 兩者都在複製區裡。
- 會因電路複製而壞：
  - `M10AdvancedRecoveryChain:183-186`（plan 已列）；
  - M5 跨重啟鏈 `M5CollapseRevisitChains:151-159`、`:233-257`（W6 的 witness 放在投影 `controller.up()`，而且要求剛載入時沒電），以及 `M5CollapseDormantChains:96`（`inertProjection` 要求 INVALID／比較器 0）。
  - plan 沒有列到這兩條鏈，C2 要處理（ledger 有 controller 的裁定）。
- 會走到 FIRST_WRITE 的 M7 段有 7 段：ExploreTrip、EntryTrip、ExploreSelect、ExploreDoor、PrepareWait、Corridor（`M7RearmGameTests`）、SealRelease。C2 本機要跑這 7 段。
- 出發時 A 沒電的案例：
  - 真正經 `startHome` 出發、要改 fixture 的，約 15 案；
  - 其中約 12 案（★）的主題就是 A 沒電、停用或拆除，要改成先出發、再讓 A 失效；
  - 多數 `powerA=false` 的案例只注入 journal 列，不經 `startHome`，不受影響。
  - 清單給 D1。

## C1 結案（2026-12-17）
- 改動（`5d107bb`）：新增 `collapse/ProjectionCircuit`，是純函式（複製區、8 種元件、支撐位置、寫入計畫）；`ChamberTierGeometry.local`；JUnit `ProjectionCircuitTest` 19 案（V01、V02，含跨等級與四個朝向）。
- Tier 1：`gradlew test` 1584 案 0 失敗。push CI run 50007755927（`d76c942`）兩平台 success。
- 一席審查：Approved，C0／I0／M4（Minor 記在 SDD ledger，給最後的整體審查）。

## C2 結案（2026-12-17）
- 改動（`f7b166c`）：
  - 新增 `collapse/ProjectionCircuitCopier`；
  - `DestinationPreparer` 在 FIRST_WRITE 成功後複製，失敗只記一則 WARN，FIRST_WRITE 的 checkpoint 用 11×11×11 的 chunk；
  - `CollapseTarget.sourceWorld`；
  - 測試：M5 新案 V03、V04、V07；改 V09、V10（V05）、`:778`、advanced 鏈、ExploreTrip（V06）；testmod 的複製開關只用在 Revisit 的 `deg-setup`。
- Tier 1：JUnit 1585/0；build＋JAR PASS；default 219/219；M5 114/114。
- 跨重啟鏈 `advanced,degraded,w4,w6,w6x` 10 個 phase 全 PASS；W10 PASS。
- 定向負控 4 項都紅在預期的案例：先寫元件、拿掉別座艙判斷、拿掉硬度判斷、拿掉 `Clearable.clear`。
- 兩席審查：
  - 技術席 Approved（C0／I0／M6）；
  - 規格席 I-1：V07 沒測到依附元件。
  
  修正第 1 輪處理 I-1 與兩席的 Minor，窄範圍複審 all addressed。
- 已知遺留：紅石燈穩定時可能讀到 2 格外（記為已知限制）；`failedSupports` 的執行期分支沒有測試走到（保護判斷已先擋下）。C2 受影響的 7 個 M7 段，併進 D1 的 14 段全跑。

## D1 結案（2026-12-17）
- 改動（`940a817`）：
  - 新增 `collapse/DepartureRootCheck`：等待段、票種 `quantumchamber_root_check`、逾時與靜默釋放；
  - `startHome` 依序做忙碌預檢、檢查 A：READY 當場出發，不合格就拒絕並設重試記號；
  - `StartRejection` 新增 6 類，加 3 則新 lang；
  - 測試：JUnit `DepartureRootCheckTest`、`DepartureLangTest`；GameTest 兩案取代 `projection_departure_skips_root_check`；M7 的出發 fixture 改成先替 A 供電。
- Tier 1：JUnit 1591/0；build＋JAR PASS；default 219/219；ExploreEntry 19、Entry 15 PASS。
- 其餘 12 個 M7 段全 PASS（含 C2 受影響的 7 段）：Main 36、Corridor 28、Select 28、Passage 24、HomeDoor 23、EntryTrip 17、ExploreSelect 22、ExploreDoor 15、ExploreTrip 14、PrepareWait 10、PrepareTimeout 8、SealRelease 13。
- 定向負控 4 項（ExploreEntry）都紅在預期的案例：檢查永遠放行、拿掉重試記號、拿掉忙碌預檢、直接送 actionbar 不經 M9 管道。
- 兩席審查 Approved；修正第 1 輪處理 6 項 Minor，窄範圍複審 all addressed。push 19:52。
- 已知遺留：
  - 忙碌預檢經協調器走不到（presence 先擋），玩家效果由 40 ticks 靜默釋放做到，V10 用直接呼叫驗到；
  - 跨重啟 `M7HomeEntryPhases` 的 reopen 列假設 A 在 2 ticks 內載入完成，要靠合併前的重型 CI 確認；
  - 第 41 tick 才釋放、READY 後 A 又卸載就重新起算 200 ticks，這兩點寫進 F1 的 spec 修訂。

## F1 裁示：版本與人工 smoke（2026-12-17 20:4x，AskUserQuestion，題目與選項由 controller 撰寫）
1. 題目：「投影艙電路（投影一出現就帶著原艙的紅石電路；從投影艙出發時原艙要有電）這一版要用什麼版本號、要不要發 GitHub Release？（目前是 1.1.0。合併 main、打 tag、發 Release 的實際執行，等合併前重型 CI 綠了，我會附終稿再問一次。）」
   - 選：「1.2.0，要發 Release（建議）」——「新增玩法，也改了出發規則，所以升次版號。CHANGELOG 新增 1.2.0 段，gradle.properties 改成 1.2.0；合併後打 tag v1.2.0、發 Release 附 JAR（執行前仍會再確認）。」
   - 未選：「1.2.0，先不發 Release」、「版本不動，只合併」。
2. 題目：spec 8.2 的 3 項人工 smoke 要怎麼做（選項：「我自己玩，給我白話步驟（建議）」「Claude 代操作」「這次不做」）。
   - 使用者打字回答：「現在沒人給你操作」。
   - controller 讀法：現在沒有人在用電腦，交給 Claude 代操作。「Claude 代操作」選項寫明代操作期間不要動電腦，這句回應的就是這一點。
- 合併 main、tag、Release、工作樹退役仍要在重型 CI 綠了之後附終稿另問（AGENTS 紅線）。

## F1 進度（2026-12-17）
- 最終整體審查（opus，`8c0ec13..940a817`）：
  - 結論 Ready to merge: Yes，C0／I0／M5，不需要改程式。
  - 合併前要做兩件事：重型 CI 全綠；V03、V04 抵達後的掉落物範圍變窄，要使用者確認（spec 文末 R-12）。
- 文件：
  - 5 份舊 spec 在文末加修訂；本 spec 文末加「實作後修訂」R-1～R-19，其中 R-6～R-8、R-12 原本標「待使用者確認」，22:1x 使用者同意（見「整合裁示」節）；
  - README 新增「投影艙的紅石電路」一節，並改 M7～M10 各段。
  - 一席審查 Needs fixes（C0／I1／M13）；修正第 1 輪之後，窄範圍複審 all addressed。
- 人工 smoke（Claude 代操作，20:54～21:22，`940a817`）：
  - S1～S6 都 PASS；
  - 「原艙沒載入時先顯示『正在檢查原艙…』」沒有實測到，原艙在 spawn chunk 內一直是載入狀態；
  - 清單在 `docs/manual-acceptance/2026-12-17-projection-circuit-manual-smoke.md`。
- 重型 CI run 50056484885（`940a817`，20:48 dispatch）：13 個 job 全 success。
  - 含 m7-validation（Windows、Ubuntu）、m6-native、cross-restart-native、m7-home-native 6 組與 aggregate。
  - restart-receipt 組（含 entry）也綠，D1 留下的「`M7HomeEntryPhases` reopen 列」確認沒問題。
- 文件 `191f6d6`（只改文件，不跑 CI）；升版 `5c275f3`：`mod_version=1.2.0`、CHANGELOG 1.2.0 段、README 版本標示。
- 升版的 push CI run 50063471317 success（build、windows-native）。它建出的 `quantumchamber-1.2.0.jar`：
  - 1,729,741 bytes，SHA-256 `6B7EA84A2AD72EF8D9482FBE47E94A2FAEFD3CFBCAD0140206A0035EDF4B27F2`，941 個 entry；
  - `fabric.mod.json` 是 1.2.0、MIT、作者 Ben513242，含 `LICENSE_quantumchamber` 與新類別；
  - 名稱含 Probe 的只有合法的 `ModPresenceProbe`，沒有 testmod、gametest 類別。
- 21:44 兩個 `gh run watch` 同時每 3 秒輪詢，撞到 GitHub API 額度上限（HTTP 403），不是 CI 失敗；改成每 5 分鐘查一次。

## 整合裁示（2026-12-17 22:1x，AskUserQuestion，題目與選項由 controller 撰寫，4 題都選建議項）
1. 題目：「QuantumChamber 1.2.0（投影艙電路）的終稿可以發布嗎？」題目內附的終稿：
   - tag v1.2.0 建在 5c275f3（升版 commit，push CI 綠）；程式碼和 940a817 相同，重型 CI 13 個 job 全綠。
   - main 以 --ff-only 從 8c0ec13 前進到分支最新。
   - GitHub Release 附 quantumchamber-1.2.0.jar：從 CI run 50063471317 取出，1,729,741 bytes，SHA-256 6B7EA84A…27F2；已核版本 1.2.0、MIT，不含測試類別。
   - Release 說明照 CHANGELOG 1.2.0 段：
     - 新增：投影艙帶著出發艙的紅石電路出現，到了通常就有電；
     - 改變：從投影艙出發前先檢查原艙有沒有電、是否啟用、結構完不完整；
     - 注意：舊投影艙不補上電路；附英文摘要。
   - 人工 smoke S1～S6 都 PASS（Claude 代操作）。

   選：「照終稿發布（建議）」——「先把結案與 CI 讀回的文件 commit 進分支，main --ff-only 前進到分支最新，建 annotated tag v1.2.0（指向 5c275f3）並 push，發 Release 附 JAR；之後寫整合紀錄，再讀回 main 與 tag 的 CI。」未選：「先合併 main，不打 tag、不發 Release」、「先不合併」。
2. 題目：「有一條自動驗收比 spec 字面窄，要你確認（AGENTS 紅線：縮小驗收要先問）。」
   - spec 的 V03、V04 寫「玩家抵達之後，預載範圍內沒有掉落物」。
   - 實作改成兩段：
     - 投影準備完成時，檢查整個預載範圍；
     - 玩家抵達之後，只檢查清場範圍（測試先清空的外框外擴 3 格）。
   - 原因：chunk 開始運作之後，天然地形會自己產生物品，抵達後看整個預載範圍會偶發紅燈；複製的元件都在清場範圍內。

   題目最後問「同意嗎？」。選：「同意這個範圍（建議）」——「spec 文末 R-12 的「待使用者確認」改成使用者已同意，附這題的原文；測試不改。」未選：「不同意，補一個斷言」。
3. 題目：「從投影艙出發時檢查原艙，有三條 spec 沒寫清楚、由我補上的規則，程式已經這樣做，README 也這樣寫：」
   1. 等待中放棄（開門、離開艙等），約 1～2 秒後釋放暫時載入的原艙；實際是第 41 tick，spec 寫「40 ticks 內」。
   2. 只有投影艙還在要求出發時，才算檢查逾時；逾時會提示，並要親手開關一次門。快到 10 秒前約 1 秒內才放棄，仍可能收到逾時；其他時候放棄，不提示、不上鎖。
   3. 原艙判定合格之後又沒載入，10 秒重新起算，否則會永遠停在檢查中。這樣會多出一種可能收到逾時的情況。

   題目最後問「同意這三條嗎？」。選：「同意三條（建議）」——「spec 文末 R-6～R-8 的「待使用者確認」改成使用者已同意，附這題的原文；程式不改。」未選：「先討論再發布」。
4. 題目：「整合紀錄併進 main 之後，投影艙電路的工作樹 .worktrees/projection-circuit 要不要退役？」
   - 分支 codex/projection-circuit 在本機與 origin 都保留。
   - 退役會一起刪掉工作樹 run/ 裡的測試世界 Circuit-smoke 與 GameTest 暫存。
   - repo 外的 smoke 證據夾 QC-acceptance-evidence\2026-12-17-circuit（72 張截圖）保留。

   選：「退役，分支保留（建議）」——「比照 G2：整合紀錄併進 main 後，以文字紀錄取代備份，刪除工作樹；退役結果由下一個任務的 Step0 記錄。」未選：「先保留工作樹」。
- controller 讀法：這些授權只用這一次，不外推為其他 main 前進、tag、Release 或刪除的授權（比照 M7～G2）。

## F1 結案（2026-12-17）
- 文件 `191f6d6`：5 份舊 spec 文末修訂、本 spec 實作後修訂 R-1～R-19、README「投影艙的紅石電路」一節與 M7～M10 各段、人工 smoke 清單；升版 `5c275f3`：1.2.0；整合裁示與讀回 `6c966ba`。
- 一席審查 Needs fixes（C0／I1／M13）；修正第 1 輪之後窄範圍複審 all addressed。最終整體審查 Ready to merge（C0／I0／M5）。
- 合併前：重型 CI 13 個 job 全綠；人工 smoke S1～S6 PASS（Claude 代操作）；JAR 核對通過。
- 已知遺留（都記在 spec 文末修訂或 README 已知限制）：
  - 「原艙沒載入時先顯示『正在檢查原艙…』」只有自動測試，人工沒實測到；
  - 紅石燈可能同步載入 2 格外的 chunk；
  - 等待中再關門看到「條件已齊，等待啟動。」；
  - 最終審查的 5 項 Minor 不改（`last` 命名、`startHome` 三個呼叫點已記成 R-19 等）。
