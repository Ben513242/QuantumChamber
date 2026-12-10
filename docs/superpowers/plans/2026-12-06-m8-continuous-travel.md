# M8 連續穿越實作計畫

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development to implement this plan task-by-task.

**Goal（目標）**　從任一站的投影艙（B、C、D…）出發時，走廊同時有一般候選門與 HOME 門：一般門以當站為準前往下一個宇宙，或留在當站（SOURCE）；HOME 門照 M7 回原艙 A。A 被拆除時，這座艙的投影變成 Dead Chamber。
**Architecture（架構）**　沿用 M7 的 `HomeSessionRecord`，加 `Optional<Explore>`（RecordVersion 3），選 HOME 時列變回 M7 列。當站端由 `HomePassage` 推進，目的端從 M5 抽出共用元件（不寫 journal 列）。UNIVERSE 的終局沿 `HomeClosure` 的 CloseIntent 與單 SID 收據；SOURCE 由 `HomePassage` 以專用 finish 入口移除。
**Tech Stack（技術基線）**　Minecraft 1.21、Yarn 1.21+build.9、Fabric Loader 0.17.2、Fabric API 0.102.0+1.21、Loom 1.7.4、Java 21、Gradle 8.8、PowerShell 7。
**對應規格（Spec）**　[binding spec v1.5](../specs/2026-12-06-m8-continuous-travel-design.md)，SHA-256 `05B3BFAE1E6EFDE2C197603C46394544C64508682268D3DC7B13B6E2AD7FB95B`（1119 行，含文末的勘誤節與修訂節；勘誤節使用者 2026-12-07 同意，已生效，第 13 節以勘誤節為準；修訂節 2026-12-08 寫入，與第 1～16 節不同的地方以修訂節為準，標 [C*] 那幾點的玩法結論與 E-3～E-6 的勘誤句是使用者裁示，其餘是 controller 決定）。修訂之前的版本是 commit `db497d9`，SHA-256 `AE882BB7379B3957D5084C3434A99BFC7555CD73AE2391BA443FCFE39DFD009F`（921 行）；勘誤之前的版本是 commit `efef17c`，SHA-256 `EBEE8EC7438C6A2E27F046D43167022456095D168F8FEEC257D859417E9B3E4F`（892 行）。範圍與使用者裁示的唯一來源是 [M8 note](../../implementation-notes/2026-12-06-m8-continuous-travel.md)；本計畫與 spec 衝突時以 spec 為準。

變更紀錄：
- 初稿（2026-12-07）。
- fix1（2026-12-07）：依規格席（C0／I3／M7）與技術席（C0／I3／M9）初審修正，並照 controller 的七點決定修改。主要改動：
  - T3 的 `HomePassage` :216 改成兩段、`owns` 在 T10 之前只收 HOME 列；T8 加守門案、T10 改寫；[P-4] 改寫（技術席 I-1）；
  - 加段拆到各段第一個類別出現的 task：T7 建 `ExploreSelect`、T9 建 `ExploreDoor`、T10 建 `ExploreTrip`（技術席 I-2）；
  - T6 依 grep 盤點補齊受 START_CHECK、暫占或 STAGING 影響的既有案例，寫明同步出發的 `StartResult` 契約；spec 文末新增勘誤節（E-1、E-2），第 7 節新增 Q5（技術席 I-3、規格席 I-2）；
  - T8 的 HOME 點門在借票前先判 Dead，送 `root_destroyed`，不改 `HomeRootTickets`（規格席 I-3）；
  - V10 的重啟、V13 與 V14(b) 的「走完」、V14(c) 補具名案（規格席 I-1）；
  - [P-6] 擴寫成 T6～T12 的暫時狀態；第 7 節開頭加「待使用者知悉」；其餘 Minor 照兩席建議。
  - 逐項對照見 SDD `plan-fix1-report.md`。
- fix2（2026-12-07）：依 fix1 兩席窄審（規格席 C0／I1／M2、技術席 C0／I1／M4，Important 是同一項）照 controller 的決定修改：T12 的寫出阻擋改用既有 flush 探針（V09 (a)）、Q1 只讀清單刪掉 T12；`entry_closure_latches_b_until_player_recloses` 改為精確替換、`reloadB` 隨 :404 案移除（spec 勘誤 E-2 同步）；1.2 第 7 點列出兩個例外；T8 守門案加 LogCapture 斷言；T9 的 production 與建段 commit 一起 push；T6 的 `StartResult` 契約補 ARMING 寫出結果不明的情形；T13、T14 的常數核對移到定向驗證之後。逐項對照見 SDD `plan-fix2-report.md`。
- 審查清零（2026-12-07）：技術席 fix2 窄審 C0／I0／M1（SDD `plan-review-tech-seat-fix2.md`；兩席上一輪是同一項 Important，由技術席一席窄審）。唯一的 Minor（T8 守門案只看 COMMIT 類 WARN）由 controller 在同一輪修正：改為斷言 `HomePassage` 對這個 SID 沒有任何 WARN。狀態：plan 已採用；第 7 節 Q1～Q5 待使用者裁示，裁示前不開始 T1。
- 使用者裁示（2026-12-07）：Q1～Q5 都選建議項（「同意兩檔（建議）」「加三段（建議）」「併入既有分片（建議）」「同意（建議）」「同意這節勘誤（建議）」），題目與選項說明原文見 M8 note「plan 採用與使用者裁示（2026-12-07）」節。spec 勘誤節已生效。可以開始 T1。
- T1 結案與 T2 備稿時的調整（2026-12-07，controller 的決定，不是使用者裁示；不改 spec、不改 T4 檔、不縮小驗收）：
  - T2 的 Step 0：T1 審查的 Minor（`DestinationPreparer.project` 的 Javadoc、`CollapseTargetTest` 的拒絕案、`m8-accept-check.ps1` 加可選的 `-ExpectedHead`）。
  - T2：`SessionJournalStore.java` 不改（列的分派在 `SessionRecoveryState.fromNbt` → `HomeJournalCodec.decode`，raw 檢重已涵蓋 Explore）；`SessionRecoveryRecord.LEDGER_ORDER` 改成 package-private 供 `Explore` 共用；`admitHome` 拒絕帶非空候選 ledger 的 M8 列（spec 7.3：ledger 只能在 SUPERPOSITION 追加，而入場不經單步邊）。
  - T3：加入 `HomeJournalBudget.compact`（:55）保留 Explore 的最小改法；代理列仍在 T4。
  - T10：加入 `CollapseService.java`（T1 品質席 M-2、M-3），見該 task 的「補充（2026-12-07）」。
  - T11：READY 之後的封存原因只寫當站權威三種與 TRR，見該 task 的「補充（2026-12-07）」。
- T2～T4 期間的調整（2026-12-07）：
  - 使用者裁示：T2、T3、T4 合併成一次完整回歸，在 T4 的候選上跑，通過後三片一起結案；其他 task 仍每片一次。原文見 M8 note「T2～T4 結案」節。
  - 以下是 controller 的決定（不是使用者裁示；不改 spec、不改 T4 檔、不縮小驗收）：
    - T3：追溯表的謂詞段依 T3 規格席 M-1 分成三類重寫，另補複製點段。
    - T3：`HomeSessionRecord` 的 SEALED→COLLAPSING 邊用 `!sealIsPermanent()`，不是 spec 7.1 表寫的 `sealIsUnreadable()`：M7 列等價，一般門列的可重試與重啟限定原因都要能重試（spec 5.6、7.3）。
    - T4：`HomeJournalBudget` 的封存判斷用 `sealIsPermanent()`，不是 spec 7.1 表寫的 `sealIsUnreadable()`：spec 7.6 的不變量要求替還會成長的列預留，可重試與重啟限定的封存列會再成長。這是較嚴的讀法。
    - T4：4096 筆全是 NEW 的列用量約 17.4 MB，超過 16 MiB，寫不進 journal；spec 7.6 末段的「可寫者皆可讀」以最多寫得進的 3945 筆驗，耗時與「輸入至多一筆」照 spec 用 4096 筆（在記憶體內）。
    - T4：代理列除了換 ledger，租約也只留筆數、換成排緊的座標，前提是每筆租約的用量固定；列舉的形狀改用 `getSizeInBytes()` 量，由 `shapeSizesMatchBoundedTracker` 核對和有界 tracker 相等。M7 列的預留值不變。
    - T7：加一項每 tick 成本的量測。T5、T6、T7、T8、T10、T12 的補充都標在各 task 的「補充（2026-12-07）」。
    - 各片的 Step 0 處理前一片的審查 Minor：T3 處理 T2 的（品質 M-5 留 T7），T4 處理 T3 品質席的，T5 處理 T4 的。
- T5 結案與 T6、T7 備稿時的調整（2026-12-07；controller 的決定，不是使用者裁示；不改 spec、不改 T4 檔、不縮小驗收）：
  - T6 的 Step 0 處理 T5 品質席的 3 項 Minor，只改註解：`P/corridor/{CorridorGeometry,CorridorPageManager}.java`、`P/chamber/QuantumBulkheadBlock.java`、`P/persistence/HomeJournalBudget.java`。
  - T6、T7、T8 的新補充標在各 task 的「補充（2026-12-07，T5 結案時）」。
  - 三項新的已知限制寫在 M8 note「M8 已知限制與技術債」節：經 Controller 方塊關門時拒絕提示被蓋掉；候選資料檔受損時投影不能出發；寫入結果不明期間換頁會被送回當站。
- T6 結案時的調整（2026-12-08；controller 的決定，不是使用者裁示；不改 spec、不改 T4 檔、不縮小驗收）：
  - T7 的 Step 0 處理 T6 正式審查的 5 項 Minor，見 Task 7 的「補充（T6 結案時）」。
  - T15 的修改清單加根目錄 `README.md`：T6 起從投影艙出發不檢查原艙，README 的「M7 正規回程」節仍寫 M7 的規則，原計畫沒有 task 負責更新（T6 規格席 minor-2）。T15 之前不合併 main，期間 README 與 feature 分支的行為不一致。
- T7、T8 結案與 T9～T12 備稿時的調整（2026-12-08；controller 的決定，不是使用者裁示；不改 spec、不縮小驗收；T4 檔只有使用者已同意的 `HomeClosure.java`）：
  - T7：建段的 commit 放在 focused 之前（`Final` 正例要求八段的 root 在同一個 HEAD）；每 tick 整列比較超過判準，套用內容相等的優化（`GenerationSettingsSnapshot`、`NewUniverseIntent`，語意不變）。
  - T8：修改清單另加 `S/README.md`、`J/collapse/CollapseLogCapture.java`（測試工具改 public）；Step 0 處理 T7 的 Minor，另改 `G/M7ExploreDepartureGameTests.java`、`J/candidate/M7ExploreCandidateTest.java`。mutation 表「選 HOME 的邊保留 Explore」拆成兩項：SSM 的提交由 `locked_message_only_in_explore_space` 殺，`HomeSessionRecord` 的選擇邊由指定的 JUnit 殺；原列的 `general_first_then_home_locked` 從不選 HOME，觀察不到。
  - T9～T12 的新補充標在各 task 的「補充（2026-12-08，T8 結案時）」。
  - 第 6.1 節的分配表依備稿更新，不加段、不減驗收：T10 多 2 案（投影 ledger 的收斂）；T11 多 1 案，封存的 8 案另成 `M7ExploreSealGameTests`，放既有的 `EntryTrip`；T12 的 `M7ExploreSourceGameTests` 6 案改放既有的 `Passage`。理由是全放新段時，以 10 次 CI 的實測單價外推，慢的機器會超過約 450 秒。使用者 Q2 的選項說明原寫封存案在 `ExploreTrip`、SOURCE 案在 `ExploreDoor`；前者 2026-12-08 約 01:10 已告知使用者，後者同日約 02:25 已告知使用者；使用者都還沒有回覆。
- T9 結案時的調整（2026-12-08；controller 的決定，不是使用者裁示；不改 spec、不縮小驗收）：T9 的審查 Minor 在 T9 內以一筆只改註解與 README 的 commit 收掉，不留給 T10 的 Step 0，因為其中一處在 T4 檔 `HomeClosure.java`，使用者只同意 T9 改；focused、mutation、建段定向在 `333b564`，完整回歸在 `24bfd1f`，兩者差異只有註解與 README。`24bfd1f` 的 CI 卡在 M7 既有案的測試準備，另加一筆只改 testmod 的 `4cc78ba`（Entry 段首案先生成區塊再等，上限不變），同 SHA CI 採計這一筆；細節見 note。
- T10 結案時的調整（2026-12-08；controller 的決定，不是使用者裁示；不改 spec、不縮小驗收、不改 T4 檔）：
  - 建段之後多兩筆：`99c136d` 修測試（兩位玩家要在同一個 tick 跨越），`3a5dbdf` 收審查意見，其中一項改程式：投影紀錄寫入失敗、之後補寫成功時，`HomePassage` 另外補登記投影保護索引。
  - 補登記的 RED 取在 `general_projection_write_failure_converges_while_waiting`，讀回故障移到 COMPLETE 那一次寫入；原本想用的 `general_close_waits_for_ledger_then_completes` 從 PASSAGE_READY 開始，索引早已登記，取不到 RED。兩案都加了斷言。
  - 當站資料永久失效、但旅程已先決定收尾的列：T11 只讓「通道剛好到期」那一種改成先封存，其餘照 M7 保留占用，列已知限制，不改 `HomeClosure`。
- 使用者裁示（2026-12-08，原文見 M8 note「使用者裁示：投影艙出現時的粒子與佔位致死（2026-12-08）」節）：T12 之後加一片 T12A（投影艙第一次出現時的粒子與佔位致死）；T12 的 4 處 spec 字句都同意。T12A 的 spec 修訂與任務內容經獨立審查後已寫入（2026-12-08；寫入方式是 controller 的決定，裁示原文不變）：spec 文末加「修訂」節（R-1～R-5、E-3～E-6；其中只有標 [C*] 那幾點的玩法結論與 E-3～E-6 的勘誤句是使用者裁示，其餘是 controller 決定），spec 新 SHA-256 `05B3BFAE…`、1119 行（全文見檔頭）；本計畫加 Task 12A，並跟著改檔頭、第 0 節、[P-5]、[P-6]、第 4 節、Task 11～15、6.1、7.0、第 8 節與第 9 節。
- T11 結案時的調整（2026-12-08；除註明者外是 controller 的決定，不是使用者裁示；不改 spec、不縮小驗收、不改 T4 檔）：
  - 開工前先做一筆只改測試的修正 `12ec798`（等投影艙區塊之前先生成，等投影艙的案改等載入同步）；T11 的 Step 0 `816cb20` 收它的審查 Minor，並刪掉因此重複的 `generateStation`。
  - 不改 `ChamberPowerCoordinator`：封存期間當站是 11；因當站自己的紀錄失效而封存時，當站是未核實的投影，比較器 0。修改清單原寫的「封存時比較器 11」只對當站紀錄正常的封存成立。（這一句是使用者裁示）使用者 2026-12-08 同意把「失效時是 0」補進 spec（M8 note「使用者裁示：投影艙出現時的粒子與佔位致死（2026-12-08）」節第 4 題第 (3) 點）；「恢復之後是 11」是 controller 的讀法。兩者已在 2026-12-08 隨 T12A 的修訂寫進 spec 修訂節 E-5（「恢復之後是 11」標為 controller 的讀法）；Task 11 修改清單的比較器項同時從清單移出，改成清單之後另起的一句。
  - 修改清單以外的檔：`G/M7ExploreSealGameTests.java` 與註冊它的 testmod `fabric.mod.json`；`G/mixin/M7HomeTransferWindowMixin.java`（以完整簽章綁 `sealCommitted`，參數型別跟著改）；`G/M7ExploreFixture.java`；`G/M7ExploreDoorGameTests.java`、`G/M7ExploreCorridorGameTests.java`、`G/M7HomeDoorGameTests.java` 只放寬 helper 的可見性（`settleGeneral` 另拆出 `awaitSettled`，內容不變）；`S/README.md`。
  - 具名案之外另加 GameTest `ready_authority_failure_seals_before_expiry`（通道開著時當站紀錄失效，以及到期那一刻先封存）與 JUnit `retryFollowsReasonClass`；T10 的 `general_projection_write_failure_converges_while_waiting` 改寫成 `general_projection_write_failure_converges_while_sealed`。
  - 可重試的封存在技術等待時也不提交（spec 只對重啟限定寫了這條）；封存寫入被拒時釋放目的世界的票（照 M7，M5 是繼續持有）；退避照 M5，確認目的地成功才重算。
  - T11 審查的 12 項 Minor：`TESTS-6` 由 CI 實測結案；`SPEC-01`、`TESTS-5`（驗證 README 的兩處）在 T11 結案文件一起改；其餘移到 T12 的 Step 0，清單在 M8 SDD `t12/step0-from-t11.md`。`PRODUCTION-01`（到期時的封存排在「全員已跨越」之前）原先選 (a)，T11 文件審查指出 (a) 會讓這個窗口停在收尾、沒有原艙的解除路徑，更正為 (b)：保留現行行為，代價列 M8 note 的已知限制表。
  - 交接 T13：封存的旅程真正重啟之後的原生列，Task 13 現在只有 `explore-ready-unreadable`（曾開通道的讀不到）。T11 建議再加兩列：D-33 的「讀不到而封存、重啟之後錯配，回到準備再改封永久」，以及「SEALED 已寫、門還沒關就崩潰」；還沒寫進本計畫，T13 備稿時決定。Task 14 沒有封存列。
- T12、T12A 結案時的調整（2026-12-09；除註明者外是 controller 的決定，不是使用者裁示；不改 spec、不縮小驗收、不改 T4 檔）：
  - T12：實作、審查與同 SHA CI 都完成；`379d976` 的完整回歸偶發失敗；使用者 2026-12-09 09:16 選 (b)，併入 T12A 的完整回歸，Task 12 的 S5 勾起來（見該 task；裁示原文見 M8 note 的 T12A 結案節）。T12 審查的 Minor 由 T12A 的 Step 0 `81f887b` 收掉；其中兩項的文件部分寫在 M8 note（`SPEC-01`＝`TESTS-01` 的 Javadoc 已在 `81f887b` 改，那則重做等當站恢復的 WARN 沒有 GameTest 殺手，列 T15 的讀碼清單；`TESTS-02` 不改程式：具名 RED `source_technical_wait_neither_seals_nor_closes` 一開始就通過，以 mutation 代替）。
  - T12A：死後收畫面改用 `onHandledScreenClosed()`（Task 12A「`ProjectionArrival` 的內容」第 4 步標註了原句）；預期值以實際為準（`portable.junit` 180 → 182、JUnit 1335 → 1337）；mutation 30 項、已知沒有殺手 7 項。審查與 fix1 見 Task 12A 的「結案」。
  - fix1 窄審三席（closure、production、測試）都是 Approved with minor，沒有 Critical 與 Important；Minor 5＋2＋2（`F1-TESTS-02`＝closure `F2`）。都不在 T12A 改程式，因為改 production（即使只有 Javadoc）會讓 `b10f596` 的完整回歸作廢。去處：只改 testmod 的三項（`F1-TESTS-01`、`F1-TESTS-02`＝closure `F2`、closure `F5` 的 M5 部分）移到 T13 的 Step 0（M8 SDD `t13/step0-from-t12a.md`），T13 照 plan 的門檻（一席審查＋定向＋同 SHA CI），不碰 `src/main`；只改 production Javadoc 的三項（closure `F1`、`PRODUCTION-F1-01` 的 Javadoc、`PRODUCTION-F1-02`＝closure `F5` 的 `ProjectionWriter` 部分）延到 T15，在最終 code pin 之前做，由 T15 的完整回歸與整分支兩席審查涵蓋（M8 SDD `t15/from-t12a.md`）；只在 SDD 的 closure `F3`、`F4` 與 `t12a/design.md` 的順序句（closure `F1` 的 SDD 部分）已在 T12A 內改好；`PRODUCTION-F1-01` 的行為面（寫入失敗、Controller 沒有寫成時，已寫的格可能在人身上）不改程式，列 M8 note 的已知限制表。這些是 controller 的決定。
  - 三項不改程式的限制列 M8 note 的已知限制表：死者的經驗可能併進範圍外的舊經驗球、村民被移除時範圍外的 POI 不釋放、寫入失敗時已寫的格可能在人身上。
- 使用者裁示（2026-12-09 09:16）：原話「T12 選 (b)，其他兩件照你的建議」（逐字），回覆無人值守期間累積的三件事。T12 選 (b) 是使用者的選擇；做法的細節，以及「其他兩件照你的建議」的內容，是 controller 的讀法，使用者可更正；原話與題目見 M8 note 的 T12A 結案節：
  - T12 選 (b)：T12 的完整回歸併入 T12A 的回歸（以 `bb4634a`、`b10f596` 兩次 PASS 代替），`379d976` 那次 FAIL 的 root 與原判保留；T12 與 T12A 一起結案，Task 12 的 S5 勾起來。
  - T13 加 `explore-unreadable-invalid`（只加這一列；T11 建議的兩列都加不建議）：Task 13～15 的常數改成原生 77 列、154 phase（aggregate `summaries=9 rows=77 phases=154`），T14 之後 85／170，T15 `-Rows 85 -Phases 170`；[P-2]、6.3、6.4、7.0 與第 7 節 Q3 的列數與常數改成 20 列（85 列）或加註（7.0 與 Q3 是使用者看過的原句，保留原句、加註）。負控數依 T13 實測，備稿估單份 744、門態彙總 834、explore 分片 127（M8 SDD `t13/prep.md` 第 2 節）。
  - V17：(c) 先以 30 分鐘為限試做 GameTest，做不出來就照 D5(ii) 加一列原生「RecordVersion 2 未選定列重啟回 B」，常數再 +1（78／156，T14 之後 86／172，T15 `-Rows 86`）；(d) 做不出來就交給 V20 的 M4～M6 既有案。見 Task 13 的「補充（2026-12-09，使用者裁示）」。
- T13 結案時的調整（2026-12-09；controller 的決定，不是使用者裁示；不改 spec、不縮小驗收；T4 檔只有 Q1 同意的 `M7HomeClosurePhases.rows()` 一行）：
  - V17 (c) 的 GameTest 做不出來，依使用者 2026-12-09 09:16 的裁示（controller 的讀法，見上一點）改成原生第 13 列 `explore-old-unselected`。Task 13～15 寫成條件式的常數照「V17 (c) 改原生列時」那一組：T13 78 列、156 phase（aggregate `summaries=9 rows=78 phases=156`），T14 之後 86／172（`summaries=10 rows=86 phases=172`），T15 `-Rows 86 -Phases 172`；[P-2] 與 6.3 的「再 +1」也成立（M8 新增的原生列是 21 列，共 86 列；6.4 寫的「新 20 列」實際是 21 列）。條件式的原句不改。
  - V17 (d) 沒有試做，交 V20 的既有案（審查 M-1，controller 接受的偏離）；細節見 Task 13 的「結案」。
  - T13 審查的 Minor：M-1、M-2 在 T13 結案文件處理；M-3～M-7 移到 T14 的 Step 0（M8 SDD `t14/step0-from-t13.md`）；M-8 記 M8 note 的技術債表。Step 0 `41446d7` 的一席補審（`t13/step0-review.md`，C0／I0／M4）的 S0-M-1～S0-M-3 也移到 T14 的 Step 0（同檔追加節），S0-M-4 不處理。
- T14 結案時的調整（2026-12-09；controller 的決定，不是使用者裁示；不改 spec、不縮小驗收；T4 檔只有 Q1 同意的 `M7HomeClosurePhases.rows()` 一行）：
  - V11 的 GT 前段依 spec V11（「不以 fixture 建列」）改成正式的 M5 A→B（草稿審查 I-3）：備稿原本沿用 fixture 造的 B，controller 判斷接受成偏離等於縮小驗收、要問使用者，所以照 spec 改寫（以 60 分鐘為限，實際在限內完成）。
  - V11 GT 的 `tickLimit` 維持 4000：D5（controller 2026-12-09 的備稿裁示，不是使用者裁示）的字面是「V11 GT 延伸後總 tickLimit＝實測最長 ×1.5」（M8 SDD `progress.md` 的「Ruling（T14 備稿）」）；本機實測最長 335 tick（修正輪 2 的 batch 定向；×1.5＝502.5），照字面改成約 500 等於收緊。修正輪 2 的同席窄審指出 CI 上的 tick 數約為本機的 6 倍（`m5_ready` 本機 33、CI 215），V11 整案在 `2bcaf71` 的 CI 實測 997 tick（窄審原本估約 1000～2000），照字面改成約 500 必然失敗；維持 4000 不是放寬，是 controller 接受的偏離（審查 M-6），已告知使用者（2026-12-09 20:0x，controller 在對話中告知）。
  - commit 分成三筆加修正輪兩筆，多了 `G/M7ExploreRunBase.java`（D2 (a)，只搬移）與 `G/M7HomeCorridorGameTests.java`（`HomeEntry` 的正式建構子）兩個檔；細節見 Task 14 的「結案」。
  - 修正輪 2（`2bcaf71`）：V11 GT 一般門段的 `general_ready` 200 → 1200（`b7a8a64` 的同 SHA CI 以 `GENERAL_READY_NOT_REACHED` 失敗：上限比照 HOME 列 READY 選錯，改成與同一案 M5 段的 NEW 準備共用），原生第 8 列的 `homeReady` 2400 → 1200（收緊，對照 M7）。T14 的 code pin 是 `2bcaf71`，它的父是 T15 第一筆 `766a7e8`。
  - Task 14 寫成條件式的常數照「V17 (c) 改原生列時」那一組成立：86 列、172 phase（aggregate `summaries=10 rows=86 phases=172`），Task 15 `-Rows 86 -Phases 172`；條件式的原句不改。
  - T14 審查的 Minor：M-1～M-3 在修正輪 1 改；M-4（第 8 列 reopen 的兩個見證只是靜止見證）不改判定，寫在 Javadoc 與驗證 README 的逐列表，並記入 M8 note 的技術債表；M-5（EntryTrip 段的 CI 外推）、M-6（tickLimit）記在 M8 note 的 T14 結案節。
- T15 結案時的調整（2026-12-10；controller 的決定，不是使用者裁示；不改 spec、不縮小驗收；沒有改 T4 檔）：
  - H05 的修正（production）：人工 smoke H05 FAIL 之後，controller 判定為 production bug，在 T15 修正（`49234af`、`eb2ed55`、修正輪 1 `531cf14`），沒有回 owning task T6；走 production 的完整門檻，`entry_unverified`、`chamber_busy` 一併修（同一個機制；規格席窄審獨立判定可以接受）。T6 時 controller 決定不修、記入技術債表的那一列因此改成「T15 已修正」。最終 code pin 因此由 `2bcaf71` 改為 `531cf14`。
  - 整分支審查：規格、品質兩席的範圍是 `acec10f..766a7e8`（當時的最終 code pin 候選），不是字面的 `acec10f..<最終 pin>`；之後的四筆各自另有審查：`2bcaf71` 由 T14 修正輪 2 的同席窄審（C0／I0／M0）；`49234af`、`eb2ed55`（production）由 H05 的規格、品質兩席窄審（規格 C0／I0／M3；品質 C0／I1）；`531cf14`（修正輪 1）只由提出 I-1 的品質席窄審（C0／I0／M1，I-1 ADDRESSED，規格席 M-3 同時關閉；M7 加速規則：fix round 只由提出的那一席窄審）；沒有對 `acec10f..531cf14` 再做一輪整分支審查。
  - accept-check 照 Task 14 寫成條件式的「V17 (c) 改原生列時」那一組：`-Rows 86 -Phases 172`（本節「最終證據」的 `-Rows 85 -Phases 170` 原句不改）；`-NegCount 826` 是 T14 的實測（`b7a8a64` 的 86 列單份完整），最終完整回歸 `run-all-63cb81bd…` 的 `M7_HOME_VERIFIED_COMPLETE` 也是 826；`-M7Game` 不變，`-JUnit 1338` 是完整回歸的實測。
  - 人工 smoke：H04 記「未驗」（前半做不出來，理由與自動涵蓋見 M8 note 的 T15 結案節）；H05 的重驗在開發 client（以 `eb2ed55` 的原始碼執行），release JAR 只重建、核內容。
  - README 除了本節「修改」列的內容，另依 M8 note 技術債表寫明要寫進 README 的兩列（通道到期先封存、永久封存的解除路徑）與整分支規格席 M-2（16 MiB 下的實際候選上限），以及品質席 M-1（出發被拒沒有提示）。
  - Task 15 的「整分支審查」「人工 smoke（第 8 節）」「文件」「main ff-only、tag、worktree 退役」四個核取框不勾，原因見各自的行末；前兩個是本筆一席文件審查（I-1、M-3）之後，controller 依本計畫的從嚴慣例（成果已完成、過程與字面不同就不勾）決定。
  - 整合狀態文件（2026-12-10）：「文件」框在 `197a132` 的同 SHA CI 48453800363 全 success 讀回之後勾選；「main ff-only、tag、worktree 退役」框的 main 與 tag 已完成，工作樹在本筆 push 之後才退役，所以仍不勾。

---

## 0. 讀法

- 路徑記號：`P/`＝`src/main/java/dev/quantumchamber/`，`J/`＝`src/test/java/dev/quantumchamber/`，`G/`＝`src/testmod/java/dev/quantumchamber/gametest/`，`M/`＝`G/mixin/`，`S/`＝`scripts/verification/`，`R/`＝`src/main/resources/assets/quantumchamber/`，`TM`＝`src/testmod/resources/fabric.mod.json`。SDD workspace：`.superpowers/sdd/2026-12-06-m8-continuous-travel/`（下稱 SDD，gitignored）。
- 程式行號以 `efef17c`（`src` 與 main `acec10f` 相同）為準；新程式還沒有行號的地方，以方法或敘述指明。
- 「推論」是讀碼推得，沒有實跑。
- `[P-n]` 是本計畫的決定（起草者提案、經 plan 審查採用；不是使用者裁示）。`[D-n]`、`[Qn]`、`[R⑤]`、`[R⑥]` 沿 spec 的記號；`E-1`、`E-2` 指 spec 文末的勘誤節；`E-3`～`E-6` 與 `R-1`～`R-5` 指 spec 文末的修訂節。
- 「T4 檔」以 M8 note「沿用 M7 的常駐規則」⑥ 的清單為準：`P/collapse/{HomeClosure,HomeRootFence,HomeRootTickets}.java`，以及 testmod 的 `M7HomeClosureGameTests`、`M7HomeClosurePhases`、`M7HomeChainPhases`、`M7HomeCloseWindowMixin`、`M7HomeFenceStartupProbe`、`M7HomeReceiptWindowMixin`、`M7NativeSaveFault`。

## 1. 共通限制與門檻

### 1.1 工作區與 git

- 只在 `.worktrees/m8-continuous-travel`（分支 `codex/m8-continuous-travel`）實作，不在 main。git 每條指令加 `-c safe.directory="C:/Users/Ben/Documents/minecraft QuantumChamber/.worktrees/m8-continuous-travel" -C "C:/Users/Ben/Documents/minecraft QuantumChamber/.worktrees/m8-continuous-travel"`。
- 逐檔 stage 本 task 表列的檔，先核 staged 清單；不用 `git add -A`，不 force-add ignored 證據，不 force push，不 rebase 已推送的分支。
- 刻意失敗的 RED commit 只留在本機，GREEN commit 之後才一起 push（比照 M7 的做法）。正常 push 有持續授權。
- 合併 main、打 tag、人工代操作、退役 worktree、刪除備份、建立 PR 或 LICENSE，各自另問使用者。

### 1.2 每片的流程（[R⑤]）

1. Step 0：讀 AGENTS 入口、spec 相關節、本 task 與前一片的 SDD 報告；處理前一片留下的 Minor（同輪修，或記入 M8 note 技術債表）。
2. 具名 RED → 最小 GREEN → 本 task 表列的 mutation（逐位元還原）→ focused。
3. 凍結本機候選 commit（乾淨 pin），跑本 task 的門檻。
4. 審查：production task 由規格、品質兩席並行；只改測試、腳本或文件的 task 或 commit 一席。fix round 由原 implementer 修，提出的那一席窄審。Critical／Important 清零才結案；Minor 不送複審。
5. push 後不等同 SHA CI 就開下一片；各片結案仍以自己的同 SHA CI 為準（CI 在背景讀回）。
6. controller 是 note、AGENTS、本計畫核取框與 SDD `STATUS.md` 的唯一 writer；核取框依實際證據勾選。
7. 各片的測試不得把 [P-6] 列的暫時行為寫成最終斷言。例外只有兩個，都由後面的片改寫：T6 對 `M7HomeSelectGameTests` :442 的暫時斷言（「其餘門位是 bulkhead、尚未發佈」），由 T7 改成「其餘門位是候選」；T8 的守門案 `general_selected_row_waits_until_branch`，由 T10 改寫成 `general_selected_row_never_takes_home_path`。

### 1.3 兩種門檻

| 種類 | 門檻 |
| --- | --- |
| production 改動 | 具名 RED→GREEN；本 task 表列的 mutation 都被具名測試殺掉並逐位元還原；focused 全過；乾淨 pin 的 Windows 本機完整回歸 `pwsh -NoProfile -File scripts/verification/run-all.ps1` 自然印出 `END ALL exit=0 HEAD=<pin>`；push 後同 SHA CI 的 Windows 各 job success。 |
| 只改測試、腳本或文件 | 一席審查；本 task 列的定向驗證；push 後同 SHA CI 的 Windows 各 job success。免 production mutation 與本機完整回歸。 |

- 不得新增 CI 段、job 或分片，不得放寬時限，不得縮小驗收；需要時依第 7 節或另行先問使用者（[R⑥]）。
- 改 T4 檔：只改第 7 節 Q1 列出、經使用者同意的部分；其他 T4 檔實作中若必須改，改之前先問。
- 依賴 spec 勘誤節（E-1、E-2）的改寫，要等第 7 節 Q5 同意；沒有同意之前遇到，停下問 controller。

### 1.4 常駐規則（照 M8 note「沿用 M7 的常駐規則」，這裡只列執行時要記得的）

- ① 只以 Windows 驗證：結案看本機 Windows 與 CI 的 Windows 各 job；Ubuntu 一行照錄、不採計、不修。M8 的 GameTest 全是 `_windows` batch，Ubuntu 依「Ubuntu 平台略過沒有本平台案例的段」各留一行 `M7_SEGMENT_PLATFORM_SKIP`。
- ② AccessDenied：唯一起點是真實 AccessDenied（含追得到的連坐）時，同一個 code pin 可換新 nonce 重跑 2 次，第 3 次停報；只改 docs 不重置。
- ③ M5 熔岩偶發：CI 同簽章不擋；本機完整回歸每個 code pin 可重跑 1 次。
- ④ CI 單一 job 有環境證據時，每個 commit 可只重跑該 job 一次。
- 變慢逾時（使用者 2026-12-07）：只限本機完整回歸，條件都符合時每個 code pin 可重跑 1 次；見 AGENTS「M8 完整回歸變慢逾時的單次重跑規則」段。
- 完整回歸不得跨本機午夜（controller 的執行規則）：開始時間＋預估總時長（最近一次實際時長加 20%）不得跨午夜。M7 結案時 2 小時 03 分；M8 加完原生列與新段後原估約 2 小時 25 分，實測 2 時 26 分～3 時 49 分（6.4）。M8 SDD `tools/start-full.ps1` 的守門照「最近一次實際時長加 20%」以 275 分估計（`b10f596` 實測 3 時 49 分），最晚約 19:25 啟動，或午夜後啟動（controller 的執行規則，2026-12-09 由 195 分改為 275 分）。

### 1.5 完整回歸與 CI 讀回

- 跑任何會做 W10 preflight 的入口（完整或 `-PreflightOnly` 的 run-all、未限 `-Only` 的 `m5-collapse-probe.ps1`）之前，依 `S/README.md`「W10 每輪固定 m5 producer → 現版 consumer」節只讀核對 producer `.worktrees/m6-w10-m5-producer` 的身分（不重建、不重套 patch），console 先 `chcp 65001` 並讀回 65001。
- 完整回歸之後，以 T1 新增的 `S/m8-accept-check.ps1` 核對 summary：`ACCEPT_FAILS=0` 且 exit 0。各 task 的預期值寫在該 task 的「門檻」。
- CI：`gh run list -R Ben513242/QuantumChamber --branch codex/m8-continuous-travel --commit <sha>`、`gh run view <id> -R Ben513242/QuantumChamber --json headSha,status,conclusion,jobs`，逐 job 看 Windows 各 job 的 conclusion（不看 run 層）。

## 2. 常用 focused 指令

下表的 `<root>` 一律是本次新的、在 `.superpowers/` 底下的 gitignored 路徑，不在失敗的 root 上重跑。

| 用途 | 指令 |
| --- | --- |
| JUnit 單一類別 | `pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M6JUnit -TestClass <類別全名> -Label <唯一標籤>` |
| M7 段（含本計畫的 `M7Explore*` 類別） | `pwsh -NoProfile -File scripts/verification/m7-ci-gametest.ps1 -Platform Windows -Segment <段> -ExpectedHead <完整SHA> -OutputRoot .superpowers/<root>/<段小寫>`，再以同參數加 `-VerifyOnly -SelfTest` 驗證，輸出 `M7_VERIFIED PASS platform=Windows segment=<段> …`。`Main` 段另含全部非規模 M7 JUnit 與兩個 JAR。 |
| 規模段 | 同上，`-Segment Scale`（輸出 `M7_SCALE_VERIFIED PASS`）。 |
| 本機逐段全跑 | `pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M7GameTest -Label <標籤>`（依清單逐段；`-M7Segment <段>` 只跑一段）。 |
| M5 GameTest（60 案） | `pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M5GameTest -Label <標籤>` |
| M4 normal（13 案） | `pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M4NormalGameTest -Label <標籤>` |
| M5 collapse 原生鏈（不含 W10） | `pwsh -NoProfile -File scripts/verification/m5-collapse-probe.ps1 -Only w1,w2,w3,w5,w7,readycommit,terminaldoor,crossedpending,trr` |
| M7 原生一族 | `pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -Family <族>`，再 `-VerifySummary <m7-home-run-*.json> -ExpectedHead <完整SHA> -SelfTest`，輸出 `M7_HOME_VERIFIED_SHARD PASS … selection=family:<族> …` |
| CI step 的 M7 fixture（單段） | `pwsh -NoProfile -File scripts/verification/ci-rule-check.ps1 -Label <標籤> -Workflow .github/workflows/build.yml -Step '<該段驗證 step 的名稱>' -GameTestXml <default GameTest XML> -M5GameTestXml <M5 GameTest XML> -JUnitDir <JUnit 結果目錄> -SourceRoot src/testmod/java -M7Segment <段> -M7GameTestXml <該段 root>/raw/gametest.xml`（`-Label`、`-Workflow`、`-Step`、`-GameTestXml`、`-M5GameTestXml`、`-JUnitDir`、`-SourceRoot` 都是必填，:17-21、:46-47；`-Step` 必須等於 :93 `$m7Steps` 表中該段的 step 名稱。XML 與 JUnit 目錄取自同一份完整回歸 root，比照 M7 T5-5 起的做法）；加 `-Mutation drop` 做負例 |
| CI step 的 M7 fixture（最後一步） | 同上的必填參數，`-Step '確認 M7 各 GameTest 段都已執行' -M7Segment Final -M7SegmentRoots <root>,<root>,…`；少給一段 root 做負例 |
| 完整回歸 | `pwsh -NoProfile -File scripts/verification/run-all.ps1`（自然 `END ALL exit=0 HEAD=<pin>`） |

## 3. 本計畫的決定

- **[P-1] 新測試類別沿用 M7 驗證工具**：新 GameTest 類別命名 `M7Explore*GameTests`，每案一個 batch，命名 `m7_home_explore_<案>_windows`，逐案列進 `S/m7-inventory.json` 的 `windows.gametest`；新 JUnit 類別命名 `M7Explore*Test`，逐案列進 `portable.junit`（規模測試列 `scale.portable.junit`）。理由：`m7-ci-gametest.ps1` 的段只接受 `^M7[A-Za-z0-9]*GameTests$`（:57），`runGameTestM7` 只選 `m7_home` 開頭的 batch（`M4LegacyGameTestFilterMixin.java:46`），JUnit 的 exact 集合只收 `M7*Test`；照這個命名，驗證工具、testmod 篩選與 CI 的集合守門都不必改。名稱裡的「M7」指驗證工具，不指 milestone。限制（`m7-ci-gametest.ps1:79-114` 的 `Assert-M7JUnitDeclarations`）：
  - JUnit 方法只能是無參數的 `void`，annotation 只能是 `@Test` 或 `@org.junit.jupiter.api.Test`；不能用 `@ParameterizedTest`、`@RepeatedTest`、`@TestFactory`、`@TestTemplate`、`@Nested`；
  - 「四個朝向逐格」「暖機 5 次、量 10 次」這類案例，要在單一方法內以迴圈與 `assertAll` 實作；
  - 每個方法都要逐筆列進 inventory（:113 的 exact 比對）。
- **[P-2] 原生列**：V16 與 V11 的原生列共 20 列，分兩族：`explore`（12 列，T13；2026-12-09 使用者裁示加 `explore-unreadable-invalid`，V17 (c) 若改原生列再加 1 列）與 `explore-trip`（8 列，T14）。列名都不超過 27 字元（`m7-home-probe.ps1` 的路徑預算以 `corridor-collapsing-partial` 27 字元為上限）。列名見 T13、T14。
- **[P-3] 交付檢查**：M7 的 accept-check 只在 M7 SDD，已隨工作樹刪除。T1 新增 tracked 的 `S/m8-accept-check.ps1`，任何一項不符時 exit 1（M7 版本不論成敗都 exit 0，見 M7 note T8「交付檢查負控」）。
- **[P-4] 謂詞與複製點的遷移**：T3 依 spec 7.1 遷移所有非 T4 檔的謂詞與複製點，對 M7 列行為不變（T3 時還沒有 RecordVersion 3 的列）。兩個例外：
  - `HomePassage` :216 改成兩段：先 `selected()`，再 `homeSelected()`；一般門列在第二段 return，直到 T10 加上一般門支。`owns`（:1217）在 T10 之前只收 `homeSelected()`。理由：T8 起有已選一般門的列，只改成 `selected()` 會讓它走進 HOME 專用流程（`commit`、A 的準備票、HOME 膜、`moveToHome`；技術席 I-1）。
  - T4 檔 `HomeClosure` 的 :137、:164、:203、:504 留到 T9。T9 之前 `HomeClosure.decide` 對一般門列回 empty（推論），而且依上一點，`HomePassage` 在 T10 之前不推進一般門列。
- **[P-5] 切片順序**：先抽共用元件與資料層（T1～T4），再做幾何（T5），之後依玩家流程：出發（T6）→ 候選（T7）→ 選門（T8）→ 終局（T9）→ 旅程（T10）→ 權威與封存（T11）→ SOURCE（T12）→ 投影艙第一次出現（T12A，使用者 2026-12-08 裁示新增）→ 原生列（T13、T14）→ 收尾（T15）。每片結束時 M7 HOME 的既有行為都完整可用。
- **[P-6] T6～T12A 之間的暫時狀態**：各片結束時，M8 的新玩法還不完整。這些狀態不會出貨：T15 之前不合併 main。feature 分支照常 push，但 **T12A 結案之前不作試玩版本**；使用者若要試玩，先告知當時的暫時狀態。
  - T6 之後：投影走廊的一般門位是 bulkhead，還沒發佈；點了沒有反應。
  - T7 之後：一般門已發佈；點一般門在 T8 之前不受理（推論：現行 `trySelect` 只處理舊候選列）。
  - T8 之後：一般門可以選定；選了之後全員回當站，列停在 MEASURED，整座艙（含 A）一直 BUSY，直到 T10（UNIVERSE）或 T12（SOURCE）加上後續流程。T8 的守門案 `general_selected_row_waits_until_branch` 斷言這個等待，T10 改寫它。
  - T9 之後：`HomeClosure` 能收 READY 的一般門列，但只有 fixture 造得出這種列。
  - T10 之後：UNIVERSE 一般門旅程可以走完；當站權威持續失效時只等待、不封存（T11 補）。SOURCE 列仍停在 MEASURED（T12 補）。
  - T11 之後：UNIVERSE 完整；SOURCE 仍停在 MEASURED。
  - T12 之後：玩法完整，只差第一次出現的致死與粒子（有人站在投影位置時仍一直等）。
  - T12A 之後：玩法完整；T13、T14 只加驗證。

## 4. 檔案責任圖

| 責任 | 主要檔案 |
| --- | --- |
| 資料層（RecordVersion 3、謂詞、封存存取、預算） | `P/persistence/{HomeSessionRecord,HomeJournalCodec,HomeJournalBudget,SessionJournalStore,SessionRecoveryState,SessionRecoveryManager,MeasuredWorldSaveCheckpoint}.java` |
| 目的端共用元件（不寫 journal 列） | 新 `P/collapse/{CollapseTarget,DestinationPreparer,UniverseCrossing}.java`、`P/collapse/ProjectionArrival.java`（T12A）；`P/collapse/{CollapseService,DestinationResolver,PassageService,ProjectionWriter}.java` |
| 出發、選門、占用 | `P/superposition/SuperpositionSessionManager.java`、`P/chamber/{ChamberPowerCoordinator,M7HomeFeedback}.java`、`P/collapse/HomeEndpointAuthority.java` |
| 走廊與候選 | `P/corridor/{CorridorGeometry,HomeDoorLayout,CorridorPageManager,CorridorRepositionService}.java`、`P/candidate/{CandidateLedgerService,CandidateDoorInteraction,SourceFamilyRef}.java` |
| 當站端旅程、SOURCE、封存 | `P/collapse/{HomePassage,OriginDoors}.java` |
| UNIVERSE 終局（T4 檔） | `P/collapse/HomeClosure.java` |
| 提示 | `R/lang/{zh_tw,en_us}.json` |
| 驗證接線 | `S/{m7-inventory.json,m7-ci-gametest.ps1,m7-home-probe.ps1,ci-rule-check.ps1,run-all.ps1,README.md}`、新 `S/m8-accept-check.ps1`、`.github/workflows/build.yml`、`TM` |

---

## 5. Tasks

### Task 1：D-4 目的端共用元件純搬移（不改行為）

**規模** M｜**T4 檔** 否｜**審查** 兩席｜**依賴** 無

**新增**　`P/collapse/CollapseTarget.java`（record：sid、chamberUuid、目的投影的 frame、Destination、被選中的候選、selectedBy、SourceFamilyRef 的 role；附 `static CollapseTarget of(SessionRecoveryRecord)`）、`P/collapse/DestinationPreparer.java`（預載、projection ledger、實體交叉檢查與衝突、ProjectionWriter、不變量再驗、原生 checkpoint、COMPLETE；回傳結果值，封存與 journal 寫入留給呼叫端）、`P/collapse/UniverseCrossing.java`（`moveToUniverse` 的呼叫、到達提示的 key）、`J/collapse/CollapseTargetTest.java`、`S/m8-accept-check.ps1`。

**修改**　`P/collapse/CollapseService.java`（`preload` :961、`project` :647-756、`repairedBeforeComplete` :757、`prepared` :770 的本體改為呼叫 `DestinationPreparer`；`ready` :796 與 `seal` :1016 留在原處）、`P/collapse/DestinationResolver.java`（`resolve(SessionRecoveryRecord)` :130 改成委派 `resolve(CollapseTarget)`）、`P/collapse/PassageService.java`（`transfer` :353、`arrived` :426 的本體改呼叫 `UniverseCrossing`）、`S/README.md`（m8-accept-check 一節）。

**不變接點（純搬移的對照）**　下列既有程式一字不改，作為「行為不變」的證據；搬移時 `CollapseService` 保留它們用到的名稱與簽章（必要時改成委派）：
- `J/collapse/CollapseServiceTest.java` :151-227 直接呼叫的 `CollapseService.preloadChunks`、`writeStep`、`WriteStep`、`writeMode`、`conflict`、`volumeChunks`（保留為委派）；
- testmod mixin 以完整 descriptor 綁定的方法與巢狀型別：`CollapseReadyHoldMixin.java:25`（`ready(…, CollapseService$Track, CollapseService$Prepare, …)`）、`CollapseSealProbeMixin.java:25-26`（`sealCommitted(…, CollapseService$Track, …)`）、`CollapseServiceCrashWindowMixin.java:26`、`CollapseSuspendMixin.java:23`（`step`）、`OriginDoorUseFaultMixin.java:32`（descriptor 含 `CollapseService$Track`）；所以 `Track`、`Prepare` 留在 `CollapseService`，`DestinationPreparer` 以參數取得它需要的欄位；
- `G/M5GameTestSupport.java:826-845` 以反射讀寫的 `CollapseService.INSTANCES`、`tracks`、`startupSessions` 與 `Track` 的 `doorLoaded`、`doorSeenLoaded`、`resolved`；
- `P/collapse/PassageService.java` 的 `arrivalKey` :438（`static`，保留為委派）。
若確實必須改上列任何一處，先列進本 task 的檔案清單、寫明為何仍是純搬移，再交審查。

**消費**　M5 既有的 `CollapseAuthorities`、`ProjectionWriter`、`ProjectionProtectionIndex`、`ChunkSaveCheckpoint`、`UniverseTransferService.moveToUniverse`。

**產出（給 T10、T11）**　`DestinationResolver.resolve(CollapseTarget): ResolveResult`；`DestinationPreparer` 的每 tick 一步，回傳「等待／完成／封存原因＋cause」，不寫 journal 列；`UniverseCrossing.cross(...)` 回傳 `UniverseTransferResult` 與到達提示 key。M8 的一般門列由 T10 以 `CollapseTarget` 的另一個 factory 建立。

**交接**　log 字句與 marker 一字不改（`CollapseLogMarkerGuardTest` 會檢查）；`ChamberCollapseDependencyGuardTest` 的相依規則照舊成立。

**具名 RED**　純搬移沒有行為 RED。以新 API 的編譯失敗當 RED：`CollapseTargetTest#legacyAdapterCarriesSelectedCandidateFrameAndDestination`、`#legacyAdapterRejectsUnsettledRows`（先寫測試、未建類別時編譯失敗，記下 root）。行為不變的證據是上面「不變接點」與 M5 的既有測試全數照舊通過。

**步驟**
- [x] S0：讀 spec D-4 與第 12 節、M5 spec §7–§10；以 grep 列出上面各方法的呼叫者與「不變接點」，記在 SDD。
- [x] S1：寫 `CollapseTargetTest` 兩案，跑 `gates.ps1 -Mode M6JUnit -TestClass dev.quantumchamber.collapse.CollapseTargetTest`，記下編譯失敗的 RED root。
- [x] S2：建 `CollapseTarget` 與 `of(SessionRecoveryRecord)`；跑同一 JUnit 至 GREEN。
- [x] S3：`DestinationResolver` 加 `resolve(CollapseTarget)`，舊入口改委派；跑 `DestinationResolverTest`。
- [ ] S4：把 `project` 一族的本體逐方法搬到 `DestinationPreparer`，`CollapseService` 留同名委派（每次只搬一個方法，搬完跑 `CollapseServiceTest`）。（不勾：成果已完成，`CollapseServiceTest` 每次搬移後都通過；但 `project` 與它呼叫的 `repairedBeforeComplete`、`proceeds`、`waitingFor` 互相依賴，一起搬，後三者沒有其他呼叫者，不留委派。）
- [x] S5：搬 `preload`、`releaseDestination` 的本體；跑 `CollapseServiceTest`、`CollapseLogMarkerGuardTest`、`ChamberCollapseDependencyGuardTest`。
- [x] S6：`PassageService` 的跨越與到達提示改呼叫 `UniverseCrossing`；跑 `PassageTransferPolicyTest`。
- [x] S7：以 `git diff --stat` 核對「不變接點」的檔案沒有變動；mutation（下表），逐項還原。
- [x] S8：寫 `S/m8-accept-check.ps1`（參數 `-RunRoot -Rows -Phases -NegCount -M7Game -RecoveryPhases -CollapsePhases`，另有可選的 `-JUnit`，給了才核 SUMMARY 行的 `junit=`；核 `END ALL exit=0`、SUMMARY 行的對應欄位、原生驗證行的 `negativeChecks`；任何一項不符時印 `ACCEPT_FAILS=<n> <項目>` 並 exit 1）。
- [x] S9：focused、凍結 pin、完整回歸、accept-check 正例與舊值負控。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| `DestinationPreparer` 的衝突判斷（原 `conflict` :937 的本體）一律回 empty | `M5UniverseProjectionGameTests.prepare_seals_a_conflict_when_another_chamber_completed_an_overlapping_projection` |
| `resolve(CollapseTarget)` 的 EXISTING 重驗略過 `gameplayEligible`（原 :242） | `DestinationResolverTest#existingIneligibleForEachRevalidationCondition` |
| `DestinationPreparer` 的寫入模式（原 `writeMode` :928 的本體）一律 FIRST_WRITE | `M5UniverseProjectionGameTests.existing_revisit_repairs_only_the_invariant_cells_and_keeps_the_interior` |
| `UniverseCrossing.cross` 在呼叫 `moveToUniverse` 之前就回成功 | `M5UniversePassageGameTests.passage_participant_crosses_to_the_same_pose_while_non_participants_and_riders_stay` |

**focused**　JUnit：`CollapseTargetTest`、`DestinationResolverTest`、`CollapseServiceTest`、`PassageTransferPolicyTest`、`CollapseLogMarkerGuardTest`、`ChamberCollapseDependencyGuardTest`；`gates.ps1 -Mode M5GameTest`；`m5-collapse-probe.ps1 -Only w1,w2,w3,w5,w7,readycommit,terminaldoor,crossedpending,trr`；M7 段 `Passage`、`HomeDoor`（`HomePassage` 用到 `PassageService` 的靜態判定，推論）。

**門檻**　production。accept-check 正例 `-Rows 65 -Phases 130 -NegCount 632 -M7Game 'Main:36,Corridor:37,Select:28,Passage:18,HomeDoor:23,Entry:15,EntryTrip:6' -RecoveryPhases 25 -CollapsePhases 69 -JUnit <本次實測>` 為 `ACCEPT_FAILS=0`；舊值負控（`-Rows 64 -Phases 128 -NegCount 607`）以具名項目失敗、exit 1。

**commit**　`test(m8): CollapseTarget RED`（本機）→ `refactor(m8): 抽出目的端共用元件（純搬移）` → `ci(m8): 新增 m8-accept-check`。

### Task 2：RecordVersion 3 的型別、codec 與 validator

**規模** M｜**T4 檔** 否｜**審查** 兩席｜**依賴** 無（可與 T1 並行開發，依序 commit）

**新增**　`J/persistence/M7ExploreRecordTest.java`。

**修改**　`P/persistence/HomeSessionRecord.java`（第 9 個 component `Optional<Explore> explore`；巢狀 `Explore`、`ExploreSeal`、`Destination`；保留 8 參數建構子＝沒有 Explore；兩個謂詞 `selected()`、`homeSelected()`；7.3 的 exact keys 與單步邊：ledger 只在選一般門的邊縮成恰好一筆、選 HOME 的邊移除 Explore 並改 RecordVersion 2／TravelCapabilityVersion 1、已選一般門的 Home 欄位規則、CloseReason 只收 5.5 子集、Destination 只在 MEASURED→COLLAPSING 寫入一次、SOURCE 列只能以三種當站權威原因封存）、`P/persistence/HomeJournalCodec.java`（RecordVersion 2／3 分派；`decode:41` 的 2 不放寬）、`P/persistence/SessionRecoveryState.java`（M6 intent validator :49-51 擴及 `Explore.CandidateLedger`；`admitHome` 拒絕帶非空 ledger 的 M8 列）、`P/persistence/SessionRecoveryRecord.java`（`LEDGER_ORDER` 改 package-private）、`S/m7-inventory.json`（`portable.junit` 逐案加入）。

**產出（給 T3 以後）**　上述型別、謂詞與 validator；`HomeSessionRecord` 的 strict decode／encode。還沒有任何 production 呼叫者建立 RecordVersion 3 的列。

**具名 RED（V01、V17 的 JUnit 部分）**　`M7ExploreRecordTest`：
- `exactKeysRoundTrip`（`RecordVersion=3`、`TravelCapabilityVersion=2`、`ExploreRevision=1`）；
- 拒絕：`rejectsVanillaSourceFamilyRefOrForeignUniverse`、`rejectsHomeKeyInLedger`、`rejectsLedgerOverCapacity`、`rejectsExploreInRecordVersionTwo`、`rejectsRecordVersionFour`、`rejectsRawDuplicateKeyInExplore`、`rejectsHomeSealedReasonOnGeneralRow`、`rejectsUnknownExploreSeal`、`rejectsHomeSelectedWithExplore`、`rejectsSourceRowSealOutsideEntryAuthorityReasons`、`rejectsSourceRowRetryForNonUnreadableReason`；
- ledger 邊界：`ledgerShrinkOutsideSelectEdgeFailsClosed`、`selectEdgeMustShrinkToSelectedEntry`、`removeReinsertFailsClosed`；
- 選擇邊：`homeSelectEdgeMatchesM7EncodingBytes`、`generalSelectEdgeKeepsOnlySelectedEntry`；
- `m7EnumsUnchanged`（`CloseReason`、`Seal` 值的集合）；
- V17：`m7DecoderRejectsRecordVersionThree`。

**步驟**
- [x] S0：讀 spec 7.1～7.3、D-1～D-3、D-12、D-22、D-23。
- [x] S1：寫 exact keys 與 round trip 的 RED；跑 `gates.ps1 -Mode M6JUnit -TestClass dev.quantumchamber.persistence.M7ExploreRecordTest`，記 RED root。
- [x] S2：加 `Explore`、`ExploreSeal`、`Destination` 與第 9 個 component；8 參數建構子委派成 `Optional.empty()`。
- [x] S3：codec 的 RecordVersion 分派與 Explore 的 exact keys；round trip GREEN。
- [ ] S4：逐一寫拒絕案（每案一步），逐一 GREEN。（不勾：成果已完成，拒絕案都通過；25 案一次寫好、一次取得 RED，再依 codec、靜態規則、單步邊、`SessionRecoveryState` 分批轉綠，不是每案一步。）
- [x] S5：寫 ledger 邊界與兩條選擇邊的 RED，再實作 validator 的邊。
- [x] S6：M6 intent validator 擴及 Explore 的 ledger；`m7DecoderRejectsRecordVersionThree`。
- [x] S7：mutation、focused、凍結 pin、完整回歸。（完整回歸依使用者裁示併入 T4 候選 `6ca400d` 那一次。）

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| validator 拿掉「ledger 只在選一般門的邊減少」 | `#ledgerShrinkOutsideSelectEdgeFailsClosed` |
| 選 HOME 的邊保留 Explore（不改 RecordVersion） | `#homeSelectEdgeMatchesM7EncodingBytes` |
| codec 不檢查 HOME key | `#rejectsHomeKeyInLedger` |
| RecordVersion 分派把 3 當成 2 | `#rejectsExploreInRecordVersionTwo`、`#m7DecoderRejectsRecordVersionThree` |
| SourceFamilyRef 不核 UniverseId 等於 EntryEndpoint | `#rejectsVanillaSourceFamilyRefOrForeignUniverse` |

**focused**　JUnit：`M7ExploreRecordTest`、`M7HomeJournalTest`、`M7CloseMatrixTest`、`SessionJournalStoreTest`、`SessionJournalSchemaFiveTest`、`CandidateJournalCodecTest`；M7 段 `Main`。

**門檻**　production。accept-check 同 T1 的值，`-JUnit` 為 T1 結案值加本 task 新增的案數。

**commit**　`test(m8): RecordVersion 3 RED`（本機）→ `feat(m8): RecordVersion 3 的型別、codec 與 validator`。

### Task 3：複製點、謂詞與封存存取的遷移（M7 列行為不變）

**規模** M｜**T4 檔** 否（`HomeClosure` 的部分留 T9）｜**審查** 兩席｜**依賴** T2

**新增**　`J/persistence/M7ExploreCopyPointTest.java`、`J/persistence/M7ExploreSealAccessorTest.java`。

**修改**
- `P/persistence/HomeJournalBudget.java`：`compact` :55 保留 Explore 的最小改法（2026-12-07 補充；`#requireReservedWithSealedGeneralRowDoesNotThrow` 需要；代理列仍在 T4）。
- `P/persistence/HomeSessionRecord.java`：保留 Explore 的 `withState`、`withLeases`、`withProgress`、`withHome`、`withClose`（:191）；`selectedAtGameTime()`；`sealCause()`、`sealIsUnreadable()`、`sealIsTransferRecovery()`、`sealIsPermanent()`、`sealBlocksClose()`；:78、:79、:84、:93、:96、:99、:107、:108、:110、:148、:151、:181 依 spec 7.1 改用存取方法。
- spec 7.1 第一張表的複製點：`P/corridor/CorridorPageManager.java`（:1153、:1215、:1381、:1545）、`P/persistence/SessionRecoveryManager.java`（:602、:615）、`P/persistence/SessionRecoveryState.java`（:445 `convergeQuarantined`）、`P/superposition/SuperpositionSessionManager.java`（:951、:1005；:1154 維持 8 參數建構）、`P/collapse/HomePassage.java`（:1405 `withHome`、:311、:527、:740）。
- spec 7.1 謂詞表中非 T4 檔的位置：`P/collapse/HomePassage.java`（:216 改成兩段：`if (!row.selected()) return; if (!row.homeSelected()) return;`，第二段註明「一般門支在 T10」；:1217 `owns` 在 T10 之前改成 `homeSelected()`；:309 改 `selectedAtGameTime()`）、`P/corridor/CorridorPageManager.java`（:868、:1002、:1082、:1150、:1178、:1184、:1347、:1497、:1507、:1518、:1529、:1584）、`P/corridor/CorridorRepositionService.java`（:73）、`P/persistence/MeasuredWorldSaveCheckpoint.java`（:56）、`P/persistence/SessionRecoveryManager.java`（:557、:568、:598）、`P/persistence/SessionRecoveryState.java`（:833）、`P/superposition/SuperpositionSessionManager.java`（:332、:758、:828、:1003、:1018、:1102、:1185、:1315、:1337）。
- spec 7.1 封存原因讀取點表中非 T4、非 `HomePassage` 的位置：`P/persistence/HomeJournalBudget.java`（:67 移到版本分派之後）、`P/superposition/SuperpositionSessionManager.java`（:421-426 `permanentSeal` 改用 `sealIsPermanent()`；:1250 log）。
- `J/superposition/M7SealReleasePredicateTest.java`（加一般門列的永久與非永久案）、`S/m7-inventory.json`。

**交接**　`HomePassage` 中型別為 `Seal` 的簽章（:856、:875、:929、:953、:1266、:1504）與 :809-814、:858-860、:880、:931-937、:992、:1258-1262、:1299 留給 T11；`HomeClosure` 的 :137、:164、:203、:504 留給 T9；`HomePassage` :216 第二段與 `owns` 留給 T10。

**謂詞遷移的追溯表**（技術席 M-5）　T3 時沒有一般門列，逐處改錯極性不會被 T3 的測試發現；下表指定每個遷移點第一個能觀察它的 task 與具名測試，並在那個 task 補一列 mutation「該點改回 `Home.selection` 判斷」。沒有測試能觀察的點，T15 整分支審查時逐點讀碼確認。

T3 規格席 M-1 讀碼後重寫（2026-12-07；行號是 `efef17c`）。列的建構子保證 `selected()` 等於「狀態保留收據」，所以同時核對狀態的謂詞改回看 `Home.selection`，對一般門列結果相同，這些點不需要 mutation。

| 類別 | 遷移點 | 處理 |
| --- | --- | --- |
| T3 已觀察 | CPM :868（`homeAttachAction`）、SRM :568（`homeReturning`）；複製點 SRM :615、SRS :445、`HomeJournalBudget` :55、`withClose` | `M7ExploreCopyPointTest` 與其 mutation |
| 之後能觀察 | CPM :1497、:1507、:1518、:1529；`MeasuredWorldSaveCheckpoint:56`；SRM :557；SSM :758 | T8 `general_selected_row_waits_until_branch`，各補一列「改回 `Home.selection`」的 mutation |
| 之後能觀察 | `HomePassage` :216、:309、:1217 | T8（守門）、T10：`general_selected_row_waits_until_branch`、`general_selected_row_never_takes_home_path` |
| 之後能觀察 | `HomeClosure` :164（T9 才改） | T9 `general_ready_expiry_closes_with_receipt` |
| 等價或到不了，不需要 mutation | CPM :1002、:1082、:1150、:1178、:1347；`CorridorRepositionService:73`；SRM :598；SSM :332、:828、:1003、:1018、:1102、:1185、:1337；SRS :833 | — |
| 有差別但沒有案能觀察 | 謂詞 CPM :1184、:1584，SSM :1315；複製點 SRM :602、CPM :1153（都有 SSM :1005 當備援） | T15 整分支審查時逐點讀碼 |
| 複製點，T6 能觀察 | SSM :951、:1005，CPM :1215、:1381 | SSM :951 → `home_entry_commits_superposition_with_entry_b`；SSM :1005 → `unselected_returns_to_station_on_milk_expiry_and_power_loss`；CPM :1215 → `home_remap_builds_no_second_home_door`、`home_remap_union_write_pending_tickets_new_lease_and_returns_to_b`；CPM :1381 → `home_retirement_write_pending_returns_to_b_with_reason`。T6 至少做一個「改回 8 參數」的 mutation（建議 SSM :1005） |
| 複製點，之後能觀察 | CPM :1545；`HomePassage` :526、:739 | T8；T10 `b_to_new_c_full_trip` |
| 複製點，之後換寫法 | `HomePassage` :310、:809、:880、:1048 | 一般門列在這幾處要改 Explore，T10、T11 改用 `withExplore`；HOME 列沒有 Explore，觀察不到差別 |

**具名 RED（V01 的複製方法、V19 的「SEALED 一般門列與 M7 列共存」）**
- `M7ExploreCopyPointTest`：`withStatePreservesExplore`、`withLeasesPreservesExplore`、`withProgressPreservesExplore`、`withHomePreservesExplore`、`withClosePreservesExplore`、`convergeQuarantinedKeepsRecordVersionThree`、`selectedCoversGeneralSelection`、`selectedAtGameTimeReadsExploreSelection`；
- `M7ExploreSealAccessorTest`：`sealCauseReadsExploreReasonOnGeneralRows`、`sealBlocksCloseExceptUnreadable`、`requireReservedWithSealedGeneralRowDoesNotThrow`（每一種 `ExploreSeal`，同一 journal 的 M7 列返還、Crossed、CLOSE 寫入照常）；
- `M7SealReleasePredicateTest#generalPermanentSealsQualify`、`#generalRetryableSealsDoNot`。

**步驟**
- [x] S0：以 grep 重新核對 spec 7.1 各表的行號（`efef17c`），差異記在 SDD。
- [x] S1：寫複製點 RED（以 RecordVersion 3 列呼叫現行的 8 參數複製，Explore 消失），記 RED root。
- [ ] S2：加保留 Explore 的 with 方法，逐處改複製點（每處一步），跑 `M7ExploreCopyPointTest`。（不勾：成果已完成；複製點一次放進去，不是每處一步，個別可觀察的點由 mutation 分別證明。）
- [x] S3：寫謂詞與選定時間的 RED；加 `selected()` 等，逐檔改謂詞位置；`HomePassage` :216 兩段、`owns` 只收 HOME。
- [x] S4：寫封存存取的 RED；加存取方法，改 `HomeSessionRecord` 與 `HomeJournalBudget:67`、SSM :421-426、:1250。
- [x] S5：追溯表寫進 SDD 報告；mutation、focused、凍結 pin、完整回歸。（完整回歸依使用者裁示併入 T4 候選 `6ca400d` 那一次。）

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| `withState` 改回 8 參數建構 | `M7ExploreCopyPointTest#withStatePreservesExplore` |
| `convergeQuarantined`（:445）改回 8 參數複製 | `#convergeQuarantinedKeepsRecordVersionThree` |
| `selected()` 只回 `homeSelected()` | `#selectedCoversGeneralSelection` |
| `HomeJournalBudget:67` 改回先 `orElseThrow()` | `M7ExploreSealAccessorTest#requireReservedWithSealedGeneralRowDoesNotThrow` |
| `sealIsPermanent()` 對一般門列一律回 false | `M7SealReleasePredicateTest#generalPermanentSealsQualify` |

**focused**　上述 JUnit 與 `M7HomeJournalTest`、`M7HomeAttachActionTest`、`SessionRecoveryManagerTest`、`SessionRecoveryStateTest`；`gates.ps1 -Mode M7GameTest`（七段全跑：遷移面廣）。

**門檻**　production。M7 GameTest 七段案數不變。

**commit**　`test(m8): 複製點與封存存取 RED`（本機）→ `refactor(m8): 保留 Explore 的複製點、謂詞與封存存取`。

### Task 4：預算代理列與寫出結果不明（V19、V22）

**規模** S～M｜**T4 檔** 否｜**審查** 兩席｜**依賴** T3

**新增**　`J/persistence/M7ExploreBudgetTest.java`（Main 段）、`J/persistence/M7ExploreBudgetScaleTest.java`（Scale 段）、`J/persistence/M7ExploreWriteOutcomeTest.java`（Main 段）。

**修改**　`P/persistence/HomeJournalBudget.java`（`compact` :55 依版本建代理列；:44 單 SID 收據檢查改用代理列；:71 版本分派；:85、:94、:103 峰值迴圈與 :101-108、:114 形狀依版本列舉，M8 列用 5.5 子集與 `ExploreSeal`）、`S/m7-inventory.json`（`portable.junit`、`scale.portable.junit`）。若下面「逐案確認」發現既有案必須改，最小改動並列進本 task。

**具名 RED**
- V19：`M7ExploreBudgetTest#candidateAppendCapacityExceededKeepsCommittedKeys`、`#selectionsCloseCrossedAndSealsFitReserve`、`#receiptCheckUsesProxyRow`、`#bothRowKindsReceiptsDecodeWithBoundedTracker`；`M7ExploreBudgetScaleTest#growthComputationUnderHundredMillis`（4096 筆 NEW、25 人、64 租約；暖機 5 次不計、量 10 次取中位數，單一方法內迴圈；計時範圍照 spec V19）、`#growthInputHasAtMostOneLedgerEntry`。
- V22（守門測試：語意是 M5／M7 既有機制，預期在現行程式就通過；不成立就保留原件回報）：`M7ExploreWriteOutcomeTest#pendingRejectsExploreAndHomeCommits`、`#oldAuthorityOnDiskClearsPending`、`#exactAttemptOnDiskRequiresRestart`、`#strictReloadReturnsAttemptedRow`。

**步驟**
- [x] S0：讀 spec 7.4、7.6、D-13、D-24、§13「`legacy_candidate_append_cannot_spend_home_remap_reserve` 與預算 JUnit」一列。
- [x] S1：寫 V19 的 RED（以整列計算時，耗時案超過 100 ms 或輸入列含 4096 筆），記 RED root。
- [x] S2：代理列與版本分派；逐案 GREEN。
- [x] S3：寫 V22 四案（以 journal 層 fixture 注入 possiblyMoved），確認在現行程式上的結果。
- [x] S4：逐案確認（spec §13）：跑 `M7HomeCorridorGameTests.legacy_candidate_append_cannot_spend_home_remap_reserve`（:923，Corridor 段）與 `M7HomeJournalTest`、`M7HomeHistoryTest`、`M7BudgetSpikeTest`，結果逐案記在 SDD；只用 RecordVersion 2 fixture 的案例預期不變。
- [x] S5：記下 `growthComputationUnderHundredMillis` 的本機中位數；push 後讀 CI Scale 段該案的中位數（技術席 M-9）。CI 值超過 50 ms（餘裕不足一半）時，在 T4 報告列為風險。
- [x] S6：mutation、focused、凍結 pin、完整回歸。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| 代理列保留整份 ledger | `M7ExploreBudgetScaleTest#growthInputHasAtMostOneLedgerEntry`（耗時案同時超時） |
| 收據檢查改回用整列 `measure(n)` | `M7ExploreBudgetTest#receiptCheckUsesProxyRow` |
| 峰值列舉漏掉 `ExploreSeal` 的形狀 | `#selectionsCloseCrossedAndSealsFitReserve` |
| `commitHomeEdge` 的 pending 檢查（SessionRecoveryState:796-799）對 RecordVersion 3 略過 | `M7ExploreWriteOutcomeTest#pendingRejectsExploreAndHomeCommits` |

**focused**　上述 JUnit、`M7HomeJournalTest`、`M7HomeHistoryTest`、`M7BudgetSpikeTest`；M7 段 `Main`、`Scale`、`Corridor`。

**門檻**　production。`Scale` 段的 JUnit 數為 11＋本 task 新增數（以 `M7_SCALE_VERIFIED` 行為準）。

**commit**　`test(m8): 預算代理列 RED`（本機）→ `feat(m8): 一般門列的預算代理列與收據檢查`。

### Task 5：M8 走廊幾何模式（D-18、D-25）

**規模** S～M｜**T4 檔** 否｜**審查** 兩席｜**依賴** T2

**新增**　`J/corridor/M7ExploreDoorLayoutTest.java`、`J/corridor/M7ExploreSpaceModeTest.java`。

**修改**　`P/corridor/CorridorGeometry.java`（:157-161：「HOME＋候選門」模式下，HOME 門格是 `HOME_MARKER`，其餘側門位是一般 bulkhead；M7 的「HOME＋全牆」與 legacy 不變）、`P/corridor/HomeDoorLayout.java`（模式列舉）、`P/corridor/CorridorPageManager.java`（Space 在 reservation 時記下模式、之後不變；`restoreHomeSpace` :882 依 RecordVersion 選模式，抽成可單測的純函式）、`S/m7-inventory.json`。

**產出（給 T6）**　reservation API 接受模式參數；M7 列照舊用 M7 模式。本 task 沒有 production 呼叫者使用 M8 模式。

**補充（2026-12-07）**（controller 的決定）　Step 0 先處理 T4 審查的 Minor，獨立一筆 commit，行為與數值不變：`P/persistence/HomeJournalBudget.java`、`HomeSessionRecord.java` 的 Javadoc 與共用 `SOURCE_SEALS`（測試的 `ENTRY_SEALS` 同樣共用，改 `J/persistence/M7ExploreRecordTest.java`）；`M7ExploreBudgetTest` 的四段 16 MiB 邊界提交移到 `M7ExploreBudgetScaleTest#reservedStepsCommitAtLimit`（Main 段的 CI 已到 408 秒；Scale 14→15 案，`S/m7-inventory.json`、`S/README.md` 同步），移動後重跑 T4 的 m5、m10、m11。保留 5 參數的 `reserveHomeInitial`，由 T6 刪除。

**具名 RED（V04 的 JUnit 部分）**　`M7ExploreDoorLayoutTest#exploreModeHasBulkheadsBesideHomeCell`（四個朝向逐格，單一方法內迴圈）、`#homeCellIsHomeMarkerInExploreMode`、`#entranceOverlayStaysAir`、`#m7HomeAndLegacyDigestsUnchanged`；`M7ExploreSpaceModeTest#restoreModeFollowsRecordVersion`（RecordVersion 3 → M8 模式；2，含選 HOME 後的前 M8 列 → M7 模式）、`#modeFixedAtReservation`。

**步驟**
- [x] S0：讀 spec 3.1、D-18、D-25；讀 `M7HomeDoorLayoutTest` 的 digest 寫法。
- [x] S1：寫幾何 RED，記 RED root；實作模式，GREEN。
- [x] S2：寫 Space 模式 RED，實作 reservation 欄位與 restore 選擇，GREEN。
- [x] S3：mutation、focused、凍結 pin、完整回歸。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| M8 模式下非 HOME 門位維持基岩 | `#exploreModeHasBulkheadsBesideHomeCell` |
| `restoreHomeSpace` 一律選 M7 模式 | `#restoreModeFollowsRecordVersion` |
| M8 模式旗標影響 M7 模式輸出 | `#m7HomeAndLegacyDigestsUnchanged`、`M7HomeDoorLayoutTest` |

**focused**　上述 JUnit、`M7HomeDoorLayoutTest`、`CorridorLayoutTest`、`M7HomeAttachActionTest`；M7 段 `Corridor`、`Select`。

**門檻**　production。

**commit**　`test(m8): 走廊 M8 模式 RED`（本機）→ `feat(m8): 走廊的 HOME＋候選門模式`。

### Task 6：從投影同步出發與 Dead Chamber（含受取消 START_CHECK 影響的既有案例）

**規模** L｜**T4 檔** 否（不碰；理由見下方「`StartResult` 契約」）｜**審查** 兩席｜**依賴** T3、T5；改寫依 E-1、E-2 的部分要等 Q5 同意

**新增**　`G/M7ExploreDepartureGameTests.java`、`J/collapse/M7ExploreEndpointClassifyTest.java`。

**修改（production）**　`P/superposition/SuperpositionSessionManager.java`（`startHome` :518-569 改成同步入場，次序比照 `startClaimed` :1359 起；不再取 START_CHECK 票（:536），START_CHECK 的續行 :571-610 不再被投影出發使用；凍結 CATALOG(當站) 的 context；建 RecordVersion 3 的 ARMING 列並以 M8 模式租走廊；不再設 `CandidateRetryRequiresLow`；START_CHECK 相關註解 :30-38、:160-162、:199-222、:510-514、:571-613、:688-703 同步改寫）、`P/chamber/ChamberPowerCoordinator.java`（B 分支沒有 STAGING，比較器 ARMING 7；Dead Chamber 與未核實送不同提示；:285 的註解）、`P/collapse/HomeEndpointAuthority.java`（D-26：不吃掉例外的分類查詢，registry 健康且紀錄不存在或 destroyed 才算 Dead）、`P/chamber/M7HomeFeedback.java`（`m8.dead_chamber`；:26 的註解）、`P/chamber/ChamberControllerBlockEntity.java`（:27 的註解）、`P/collapse/HomeDoorInteraction.java`（:16 的註解）、`R/lang/{zh_tw,en_us}.json`（`m8.dead_chamber`；`m7.entry_unverified` 改字句）。

**`StartResult` 契約**（推論，S1 以測試確認）
- 同步出發成功時，`startHome` 照 A 的 `startClaimed`（SSM:1394-1402）回 `StartResult.STAGING`；被拒回 `REJECTED`；不回 `ARMED_ONLY`、`STARTED`。所以 `M7EntryCoordinatorTest.startResultsMapToComparator`（:194-201）與共用 fixture `M7HomeCorridorGameTests.HomeEntry.requireStarted()`（:1244-1246）不變。
- 暫占在回傳之前就釋放（照 `start` 的 `finally cancelProvisional`，SSM:1355-1357）。所以「受理之後讀暫占 SID」的地方改讀 journal 列的 SID。
- ARMING 寫出結果不明時也回 `STAGING`；同一個 SID 的暫占與 reservation 保留到收斂（沿 M7 `admitHomeStart` 的放棄路徑，SSM:685-694），不放入 runtime。T6 S3 以 `unchecked_home_arming_keeps_chamber_busy_until_converged`（它先 `requireStarted()`，再以 `provisionalSid` 讀到非 null 的 SID）確認；不成立時停下問 controller。
- `HomeRootTickets` 的 START_CHECK 分支（:109、:165、:205）呼叫 SSM 的 `ownsProvisional`、`cancelProvisional`；這兩個方法 A 出發也用，保留不改，所以不必改 T4 檔 `HomeRootTickets`。`Purpose.START_CHECK` 與 API 保留（spec 第 12 節）。

**修改（測試；依 grep 盤點，分類見 SDD `plan-fix1-report.md` 第三節全表）**
- 精確替換（只換讀法，斷言不變）：
  - 受理之後讀 `provisionalSid` 的地方改讀 journal 列的 SID：`G/M7HomeEntryGameTests.java` 的 `entry_busy_elsewhere_shows_eleven_and_never_starts`（:223，E-2）與 `entry_closure_latches_b_until_player_recloses`（:328；解鎖後的新 SID 改讀 journal 列，比較器 7、B 斷電取消與 latch 的各項斷言保留；E-2）；原生 `G/M7HomeEntryPhases.java` :483-502 與 reopen 的新 SID（:768-789，E-2）；`G/M7HomeTransferPhases.java` :573-574；`G/M7HomeCorridorPhases.java` :419-420；`G/M7HomeEntryTripGameTests.java` 的 `root_stop_unlocks_only_after_checkpoint`（:213-214）、`afterRootStop`（:293-294）、`expiredEffect`（:319-325）、`formal_a_and_b_reload_independently`（:351-368）、`loadSync`（:504-507）、`homeReentry`（:568）；
  - 比較器「STAGING 7」的斷言改等 ARMING 7：`M7HomeEntryGameTests` :127、:278、:295、:308；`M7HomeEntryTripGameTests` :125、:214、:294、:320、:352；
  - journal 全等的精確替換（spec §13 第 1 列，逐字）：「除 `Explore.CandidateLedger` 外全等，且 ledger 只含合法、非 HOME key 的 entry」：`G/M7HomeCorridorGameTests.java` :56（:83、:85-88）；`:758` 的 bulkhead 集合改成「入口正門∪M8 候選門位」；`G/M7HomeSelectGameTests.java` :442 暫改為「HOME 門格永不定位成候選；其餘門位是 bulkhead、尚未發佈」（T7 再改成「其餘門位是候選」）。
- 語意改寫（保留的斷言寫在括號內）：
  - `M7HomeEntryGameTests.entry_start_messages_follow_root_status`（:622）：LOW、DISABLED、INVALID_STRUCTURE 出發成功，點 HOME 時收到原因（spec §13）；DESTROYED 改斷言 Dead Chamber 拒絕出發、比較器 0、送 `m8.dead_chamber`（E-1，承接 V03）；`unverifiedAttempts`（:697）保留，提示改斷言 `m7.entry_unverified`；TIMEOUT、RELOAD 與 START_CHECK 票讀取故障三個子情境移除（E-2）；
  - `entry_unverified_projection_stays_inert`（:84；spec §13）；
  - `entry_low_cancels_staging_and_unselected_corridor`（:265；B 斷電取消 ARMING 與未選定走廊；spec §13）；
  - `door_close_paths_keep_origin_flag_and_survive_callback_failure`（:556；關門路徑與 callback 失敗不影響；B 的重試記號改斷言維持 false；E-2）；
  - `door_close_tells_chamber_busy_only_when_other_end_busy`（:884；`m7.chamber_busy` 只在另一端忙時送出；E-2）；
  - `M7HomeEntryTripGameTests` 的 `closeB`（:119）:127「受理之後重試記號為真」移除（E-2），其他照 spec §13；
  - `M7HomeCorridorGameTests.home_start_cleanup_fault_after_checked_arming_keeps_runtime`（:506）、`unchecked_home_arming_cleanup_fault_keeps_lock_until_converged`（:541）：故障點改到同步出發的 `finishProvisional`、`homeAbandons`＋`finishHomeAbandoned`（「checked ARMING 後不留沒有 runtime 的列」「未確認收斂前保留鎖」；spec §13）；`failFirstRootTicketRemoval`（:1286-1302）改到新的故障點；
  - `M7HomeCorridorGameTests.HomeEntry.cancelOwnStart`（:1250）：改以正式取消（全員返還當站）結束自己的出發（呼叫者的斷言不變；E-2）；
  - `M7HomeSelectGameTests.home_arming_quarantined_keeps_lock_until_converged`（:993）、`home_arming_rejected_before_write_releases_at_once`（:1040）：注入點改到同步出發中的 `admitHome`（「收斂或被拒時解除暫占與 reservation、不再 busy」；START_CHECK 票的斷言改成 A 的票數恆為 0；E-2）。
- 移除（spec §13）：`M7HomeEntryGameTests.entry_start_check_rejection_waits_for_reclose`（:404；它唯一呼叫的 private 方法 `reloadB` :449 一併移除，E-2）、`entry_start_check_timeout_and_reload_wait_for_retrigger`（:492）、`M7HomeCorridorGameTests.start_check_released_on_reload_and_timeout`（:424）。
- 不變（盤點過，理由）：
  - `M7HomeCorridorGameTests.unchecked_home_arming_keeps_chamber_busy_until_converged`（:386）：依上方 `StartResult` 契約，ARMING 寫出結果不明時回 `STAGING` 並保留同一個 SID 的暫占，`provisionalSid` 仍讀得到；S3 確認，不成立時停下問 controller；
  - `start_home_refuses_latched_entry`（:148）、`start_home_checkpoint_unavailable_has_no_side_effects`（:465）：被拒時沒有暫占，`cancelOwnStart` 不會被呼叫到（推論）；
  - `HomeEntry` 的 `requireStarted`、`timeout`、`finish`、`requestSettle`、`closeOutResidue` 與 `M7HomeSelectGameTests` 的 `watchQuarantinedArming`、`watchRejectedArming`、`occupyReceipt`：只把 `provisionalSid` 當診斷或斷言它為 null，同步出發後仍成立；
  - `M7HomeEntryTripGameTests` 的 `enterB`（:109-110）、`rootStop`（:251-253）、`noNewSid`（:732-733）：斷言「沒有暫占」，同步出發後仍成立；
  - `M7HomeEntryGameTests.comparatorStages`（:168-207）：直接呼叫 `claimProvisional`（API 保留），斷言的是暫占期間 A 受保護，同步出發後照舊（推論；S6 核對）；
  - `M7HomeAuthorityGameTests`（:101、:107、:176、:443-447）：直接以 `Purpose.START_CHECK` 測 `HomeRootTickets`，API 保留；
  - JUnit `ChamberPowerCoordinatorTest`（:16、:55、:124）、`M7RearmLatchTest`（:78）：A 出發的 `STAGING`；`M7EntryCoordinatorTest`（:201、:230）：見上方 `StartResult` 契約；
  - testmod 工具 `M7HomePassageSupport.holdStartCheck`（:677）、`HomeTicketFaultFixture`（:24、:63）、`HomeEntry.delayRootTicket`（:1256）：不再被出發路徑使用，保留不刪（spec §13）；需要擋票的新案改擋 SELECT_CHECK 票（T8）。
  - 只改註解：`M7HomeEntryGameTests` :81、`M7HomeEntryTripGameTests` :60、:196-197、`M7HomeSelectGameTests` :1030-1034。
- 原生：`G/M7HomeEntryPhases.java`（:99、:473-502 改等 ARMING、:768-789）、`G/M7HomeTransferPhases.java`（:486、:572-574）、`G/M7HomeCorridorPhases.java`（:416-420）；若 runner 對這些列斷言 START_CHECK 相關事件，最小同步 `S/m7-home-probe.ps1` 的預期（推論：需要時才改）。列數不變。`corridor-arming`、`corridor-superposition` 兩列的 crash 當下加斷言「列是 RecordVersion 3」，reopen 確認「回 exact B、列移除、A 不變」（V10 的重啟子情境）。
- `S/m7-inventory.json`（移除 3 案；新類別暫放 `Entry` 段）、`TM`（註冊新 GameTest 類別）、`S/README.md`（預期數字）。

**Step 0**　以 grep（`provisionalSid|holdStartCheck|delayRootTicket|cancelOwnStart|START_CHECK|StartResult.STAGING|ownEntryStaging`）重新盤點 testmod、JUnit、production 與原生 phase 檔，與上面的分類比對；另盤點斷言「整列全等」或「journal 全等」的 M7 GameTest 與原生列。新發現的案例只允許上面三種處理；其他放寬，或需要 spec 勘誤之外的改寫，先問使用者。

**補充（2026-12-07）**（controller 的決定）
- 修改清單加 `P/corridor/CorridorPageManager.java`，只刪 5 參數的 `reserveHomeInitial`（T5 留給 M7 呼叫點的多載，本 task 換成指定模式的版本之後就沒有呼叫者）。
- 修改清單加 `P/candidate/M6CandidatePolicySelector.java`：投影出發凍結候選 context 時不要求設定 lease。否則 `/reload` 失敗或重疊之後，投影艙不能出發，也走不到 HOME 門；M7 在同樣情況下可以回家（T6 草稿審查，兩席同一項）。A 出發的條件不變。補一個「reload 失敗後投影仍能出發」的子情境。
- 修改清單另加 `P/superposition/SuperpositionSession.java`（spec 第 12 節已列）、`G/M7HomeProbe.java`、`M/M7EntryCoordinatorMixin.java`、testmod 的 `quantumchamber-test.mixins.json`（在 `admitHome` 開頭加只用一次的故障接縫）、`J/chamber/M7HomeFeedbackTest.java`；都不是 T4 檔。
- `formal_a_and_b_reload_independently` 改列語意改寫：ARMING 與 SUPERPOSITION 遇到 `/reload` 都保留原列、不另開 SID；拿掉的只有「`/reload` 取消出發檢查」，那是使用者第 9 題已取消的行為。

**補充（2026-12-07，T5 結案時）**（controller 的決定；來源是 T6 草稿審查，C0／I1／M9）
- 修改清單另加 `G/M7HomePassageSupport.java`（失敗時的正式收尾由各 fixture 共用）與新檔 `M/M7HomeRootAcquireCountMixin.java`（計數 `HomeRootTickets.acquire`，證明出發整段沒有取 A 的票；不改 T4 檔本身）。
- 「reload 失敗後投影仍能出發」做成新案 `projection_departure_reaches_home_door_after_failed_reload`，`Entry` 段共 22 案；另加 mutation「投影出發接回要求設定 lease 的入口」。
- `select_check_messages_follow_root_status_and_building_hint` 補「受理之後 A 的紀錄才被移除」的子情境：`root_destroyed` 提示原本只由出發案斷言，E-1 把那裡改成 `m8.dead_chamber` 之後沒有人驗。
- discovery 或 entropy 檔遺失、損壞時投影不能出發，本 task 不處理，列已知限制。
- `cancelProvisional` 的簽章與對 A、`HomeRootTickets` 的行為不變，但拿掉「投影出發還在等 A 的檢查」那個分支（設重試記號、送 `check_timeout`）：等待狀態移除之後它不可能成立，spec 7.8 也要求不再設重試記號。上面寫的「保留不改」以此為準。

**具名 RED**
- V02：`M7ExploreDepartureGameTests.projection_departure_skips_root_check`（A 斷電、停用、拆一格牆、chunk 未載入四子情境；整段 A 的 `quantumchamber_home_root` 票數恆為 0、不送 `m7.checking_root`）、`projection_departure_checked_arming_before_return`（start 回 `STAGING` 時 flushed 已有 checked ARMING 的 RecordVersion 3 列，SourceFamilyRef＝CATALOG(B)，暫占已釋放）；
- V03：`dead_chamber_blocks_departure`（比較器 0、沒有暫占／journal／票、`m8.dead_chamber` 恰一則；還原後同一次刷新就出發）、`dead_chamber_unhealthy_registry_sends_unverified`；
- V10：`unselected_returns_to_station_on_milk_expiry_and_power_loss`、`unselected_returns_to_station_after_relog`、`corridor_death_respawns_at_station`；重啟子情境由原生 `corridor-arming`、`corridor-superposition` 承接（見上）；
- V17（部分）：`legacy_entry_retry_flag_clears_by_m7_rules`（M7 時期設下的 `CandidateRetryRequiresLow` 依 M7 規則清除；M8 不再設定）；
- JUnit：`M7ExploreEndpointClassifyTest#healthyRegistryMissingRecordIsDead`、`#destroyedRecordIsDead`、`#unhealthyOrThrowingRegistryIsUnverified`。
- 以上 GameTest 都以 `M7HomeProbe.enableEntry` 開啟 B 分支（比照 M7 Entry 段），batch `m7_home_explore_<案>_windows`。

**步驟**
- [x] S0：Step 0 盤點；讀 spec 第 2、6 節、D-6、D-7、D-26、§13 與勘誤節；確認 Q5 的裁示。
- [x] S1：寫 V02、V03 的 RED（現行程式會取 START_CHECK 票、Dead 與未核實同提示），記 RED root。
- [x] S2：`HomeEndpointAuthority` 分類查詢與 JUnit，GREEN。
- [x] S3：`startHome` 同步入場與 RecordVersion 3 ARMING；以 `projection_departure_checked_arming_before_return` 確認成功時的 `StartResult` 契約，以 `unchecked_home_arming_keeps_chamber_busy_until_converged` 確認 ARMING 寫出結果不明時的契約（不成立時停下問 controller）；V02 GREEN。
- [x] S4：協調器 B 分支與提示、lang；V03 GREEN。
- [x] S5：寫 V10、V17 的案並 GREEN。
- [ ] S6：依上面的分類改寫既有 GameTest（每個類別一步），各段 focused；核對「不變」各項的推論。（不勾：成果已完成，四個類別都改寫，各段 focused 通過，「不變」各項也已核對；四個類別共用 helper，一次放進去再逐段跑，不是每個類別一步。）
- [x] S7：改寫原生 entry、transfer、corridor 族的預期，三族 focused。
- [x] S8：mutation、凍結 pin、完整回歸。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| `startHome` 重新取 START_CHECK 票（恢復 :536） | `projection_departure_skips_root_check` |
| 分類查詢把讀取例外當成 Dead | `M7ExploreEndpointClassifyTest#unhealthyOrThrowingRegistryIsUnverified`、`dead_chamber_unhealthy_registry_sends_unverified` |
| `resolveEntry` 不成立時仍出發 | `dead_chamber_blocks_departure` |
| 出發時建 RecordVersion 2 的列（沒有 Explore） | `projection_departure_checked_arming_before_return` |
| context 的 SourceFamilyRef 用 VANILLA | `projection_departure_checked_arming_before_return` |

**focused**　新 JUnit、`M7EntryCoordinatorTest`、`M7HomeFeedbackTest`、`ChamberPowerCoordinatorTest`；`gates.ps1 -Mode M7GameTest`（七段）；`m7-home-probe.ps1 -Family entry`、`-Family transfer`、`-Family corridor`（各自 `-VerifySummary … -SelfTest`）。

**門檻**　production。accept-check：`-M7Game` 的 `Entry` 為 15－2＋9（22 案；本 task 的新案暫放 `Entry`）、`Corridor` 為 36；原生 65 列不變。

**commit**　`test(m8): 投影同步出發 RED`（本機）→ `feat(m8): 從投影同步出發、Dead Chamber 分流` → `test(m8): 改寫受出發檢查取消影響的既有案例`。

### Task 7：候選發佈：以當站為準（D-9、D-20、D-27）；建 `ExploreSelect` 段

**規模** M｜**T4 檔** 否｜**審查** production 兩席；建段的 CI commit 一席｜**依賴** T4、T6；建段要等 Q2 同意

**新增**　`G/M7ExploreCorridorGameTests.java`、`J/candidate/M7ExploreCandidateTest.java`。

**修改**　`P/candidate/CandidateLedgerService.java`（M8 列的提交 port：來源 snapshot 取當站 catalog；失敗的 key 不發佈、只對失敗的 key 做 per-SID 退避；新頁照常；容量上限不讓 session 失敗；不呼叫 `onUnknownSourcePreset`）、`P/candidate/CandidateDoorInteraction.java`（M8 space 的 HOME 門格不定位成候選）、`P/candidate/SourceFamilyRef.java`（只改註解）、`P/corridor/CorridorPageManager.java`（M8 space `publishable` :461；`candidateDoor` :329 排除 HOME 門格；批次發佈）、`G/M7HomeCorridorGameTests.java`（:758 加「新實例發佈候選」）、`G/M7HomeSelectGameTests.java`（:442 改成「其餘門位是候選」，:467-469 的 entropy 與 discovery 位元組照留）、`S/m7-inventory.json`、`TM`、`S/README.md`。
建段的 CI commit（見 6.1）：`S/m7-inventory.json` 的 `gametestSegments` 加 `ExploreSelect`（`M7ExploreCorridorGameTests` 由 `Entry` 移入）、`.github/workflows/build.yml`（`ExploreSelect` 的執行、驗證、artifact 三個 step；:55、:177 的段名守門字串）、`S/ci-rule-check.ps1`（:36 的 ValidateSet、:93 的 `$m7Steps` 表）、`S/m7-ci-gametest.ps1`（只改註解）、`S/README.md`。

**補充（2026-12-07）**（controller 的決定）
- 量長 ledger 的每 tick 成本：走廊中每 tick 至少 5 次整列比較（`authorityChecked`、`HomePassage`、`CorridorPageManager`），每筆 NEW 的 `equals` 都複製整份設定（T2 品質席 M-5，推估 1000 筆約 10 ms，沒有實測）。實測後太慢時，改 `GenerationSettingsSnapshot`／`NewUniverseIntent` 的 `equals`，語意不變；改動的檔列進本 task。
- M8 列在 16 MiB 邊界上每 tick 重試候選追加可能拖慢伺服器（T4 備稿），退避要涵蓋容量不足。
- `CandidateLedgerService.sourceSnapshot` 取不到設定 lease（`CONTEXT_UNAVAILABLE`，例如 `/reload` 失敗之後）也算 D-20 的「NEW 來源取不到」：只延後該 key，不讓 session 失敗（T6 草稿審查）。

**補充（2026-12-07，T5 結案時）**（controller 的決定；來源是 T7 備稿與草稿審查，C0／I1／M8）
- 修改清單另加 `G/M7HomeCorridorPhases.java`、testmod 的 `persistence/M7CapacityFixture.java`（讀磁碟改用正式的 M6 validator 解碼；原本的入口一律拒絕 NEW 候選，發佈之後兩個原生列會失敗；判定不放寬）、`G/M7HomeEntryTripGameTests.java`、`J/candidate/CandidateResolverTest.java`（這兩檔都只放寬 helper 的可見性）。`CandidateDoorInteraction.java` 留到 T8 才改。
- 候選追加沒有成立時（16 MiB 的 `CapacityExceeded`、其他 REJECTED、RESTORED）都用 per-SID 退避。spec 有兩種寫法：第 4 節與 D-20 對「寫入沒有成立」用退避，D-20 的理由也列了 `CapacityExceeded`；7.4 對 `CapacityExceeded` 與 REJECTED 寫「下一批重提」。這裡以第 4 節與 D-20 為準，因為走廊每 tick 都會形成下一批，照 7.4 字面就是每 tick 重算整份 journal。V19 的驗收不變；差別只在重試的時間（200→12000 tick）。2026-12-07 18:05 在對話中告知使用者，尚未回覆。4096 筆填滿之後不再重試（D-27；選定之前 ledger 只增不減）。
- 走廊中讀不到 entropy 或 discovery 檔時，整批延後、退避、WARN 一則，已發佈的門與 HOME 門照常。spec 第 4 節的「範圍」沒有列這一種；依 D-20 的「候選無法產生」處理，M4 的 fail closed 照舊（不發佈新門、不重新產生 entropy）。
- 每 tick 整列比較的判準：SUPERPOSITION 期間每 tick 約 7 次合計，357 筆不超過 1 ms、1000 筆不超過 2.5 ms；超過就改 `equals`（語意不變）。
- production commit 與建段的 CI commit 一起 push，本機完整回歸在建段之後的 pin 跑一次，結案採計該 pin 的同 SHA CI（單獨 push production 時，`Entry` 段外推約 411～471 秒，會碰到約 450 秒回報線）。
- `home_corridor_walls_never_produce_candidates` 改名為 `home_door_never_candidate_other_doors_are`。
- `HomeEntry.superpositionReady` 多等候選都處理過一次（已寫入，或已失敗、在退避），等待變嚴，既有斷言不變。
- V18 的 flat：M7 的 GameTest server 是 normal，所以案例期間把 registry 裡 canonical 主世界的設定換成真的 flat，收尾還原；production 的偵測沒有替換。

**補充（T6 結案時，2026-12-08）**（controller 的決定；來源是 T6 正式審查，C0／I0／M6）　Step 0 獨立一筆 commit，只改 testmod 與 `S/README.md`，案數、batch、tickLimit 不變：
- `root_stop_unlocks_only_after_checkpoint` 的「沒有新 SID」改為同時讀 journal（同步出發之後，只讀暫占看不到新的 SID）；
- `home_arming_rejected_before_write_releases_at_once` 補「被拒不設重試記號」，並加「候選資料讀不到而被拒」的子情境；
- V02 案的取樣範圍與 Javadoc 相符；
- `entry_unverified_projection_stays_inert` 補「投影未核實、A 同時已移除，仍送 `m7.entry_unverified`」（D-26 的優先次序）；
- `S/README.md` 的 corridor 族兩列同步 T6 的切點與新斷言；
- 另做三項 mutation：被拒之後不解除暫占、被拒時恢復重試記號、`deadChamber` 不要求投影已核實。

**具名 RED**
- V04：`M7ExploreCorridorGameTests.explore_corridor_publishes_candidates_beside_home_door`（四朝向；ledger 沒有 HOME key；`candidateDoor(HOME 門格)` 與 `homeDoorAt(候選門格)` 都 empty；入口 overlay 全是 AIR；換頁後仍恰一扇 HOME 門、新實例的一般門照樣發佈）、`a_corridor_station1_positive_stays_candidate`；
- V06：`station_rules_follow_entry_universe`（same-seed／toggle／random 依 B；EXISTING pool 不含 B、不含 canonical、含別座艙發現的宇宙）、`reload_keeps_frozen_explore_candidates`；
- V18：`unknown_preset_station_hides_new_doors_only`（NEW key 不發佈、session 不失敗、沒有返還、WARN 恰一則、SOURCE 與 EXISTING 照常、HOME 可回 A、退避期間新頁照常；回到 A 之後再從 B 出發不會被彈回）、`unknown_preset_worst_case_returns_by_expiry`；
- JUnit：`M7ExploreCandidateTest#homeKeyExcludedOnlyForExploreRows`、`#failedKeysBackOffNewKeysStillPublish`、`#capacityStopsPublishingWithoutFailing`、`#sourceSnapshotUsesStationCatalog`。

**步驟**
- [x] S0：讀 spec 第 4 節、D-9、D-19、D-20、D-27、7.4 情況一；Step 0 Minor。
- [x] S1：寫 V04 RED（M8 space 不發佈），記 RED root；`publishable` 與 `candidateDoor`，GREEN。
- [x] S2：寫 V06 RED；來源 snapshot 與 pool 以當站為準，GREEN。
- [x] S3：寫 V18 與 JUnit 的 RED；逐 key 退避與容量語意，GREEN。
- [x] S4：改寫 M7 既有兩案的候選部分。
- [x] S5：mutation、focused、凍結 pin（新類別暫放 `Entry`；完整回歸移到 S6 之後）。（focused 在建段後的 pin 跑，見變更紀錄。）
- [x] S6：Q2 同意後，建段的 CI commit：`ci-rule-check.ps1` 對 `ExploreSelect` 跑正例與 `-Mutation drop` 負例、`Final` 正例與缺 `ExploreSelect` 的負例（指令見第 2 節）；`gates.ps1 -Mode M7GameTest -M7Segment ExploreSelect` 一次；一席審查。之後在這個 pin 跑完整回歸。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| M8 列不排除 HOME key | `explore_corridor_publishes_candidates_beside_home_door`、`#homeKeyExcludedOnlyForExploreRows` |
| A 出發的列也排除 HOME key | `a_corridor_station1_positive_stays_candidate` |
| 來源 snapshot 改取 canonical | `station_rules_follow_entry_universe` |
| 失敗的 key 讓 session 失敗（恢復 M4 failSession） | `unknown_preset_station_hides_new_doors_only` |
| 退避擋住同 session 的全部 key | `#failedKeysBackOffNewKeysStillPublish` |

**focused**　新 JUnit、`CandidateLedgerServiceTest`、`CandidateResolverTest`；M7 段 `Corridor`、`Select`、`Entry`（新類別暫放處）；`gates.ps1 -Mode M4NormalGameTest`（A 出發不變）。

**門檻**　production（S5）；CI commit 只改腳本與設定（S6）。

**commit**　`test(m8): 當站候選 RED`（本機）→ `feat(m8): 投影走廊發佈以當站為準的候選` →（Q2 同意後）`ci(m8): 新增 ExploreSelect 段`。

### Task 8：選門：一般門選定與 HOME 占住（D-3、D-8、D-10、D-21、D-28、D-29）

**規模** M～L｜**T4 檔** 否（不改 `HomeRootTickets`，見下）｜**審查** 兩席｜**依賴** T7

**修改**　`P/superposition/SuperpositionSessionManager.java`：
- HOME 占住：受理 :1055-1080 起到請求結束；占住期間其他人點門送 `m8.home_selecting`、原點門者點一般門送 `m7.checking_root`；`continueHomeSelects` :1092；HOME 選定邊 :1154 產生沒有 Explore 的 RecordVersion 2 列；HOME 選定的寫出沒有成立時沿 M7 送 `m7.select_failed` 並放開占住。
- **A 被拆除時的 HOME 點門（規格席 I-3）**：`requestHomeSelect` 在借 SELECT_CHECK 票（:1073）之前，以 T6 的分類查詢判斷 A；registry 健康而且紀錄不存在或 destroyed 時，送 `root_destroyed`（「原艙已拆除或身分不符，無法回程。」）給點門者、回 FAIL、不借票、不建立占住。理由：`HomeRootTickets.acquire` 在 A 未登記時直接回 empty（`HomeRootTickets.java:66-67`），現行程式在 :1074 靜默 FAIL。修正放在 SSM，`HomeRootTickets`（T4 檔）不改；其他讓 `acquire` 回 empty 的情形維持 M7 的行為。

`P/candidate/CandidateLedgerService.java`（`trySelect` :92 的 M8 路徑：選定邊縮 ledger；寫出沒有成立時不整組返還）、`P/candidate/CandidateDoorInteraction.java`（:51-58：M8 列選定失敗送 `m8.select_failed`、不 `failSession`；占住期間拒絕；選定後「候選已鎖定。」只限 M8 space）、`P/chamber/M7HomeFeedback.java`、`R/lang/{zh_tw,en_us}.json`（`m8.home_selecting`、`m8.select_failed`）、`J/chamber/M7HomeFeedbackTest.java`（新 key 兩份 locale）、`G/M7ExploreCorridorGameTests.java`、`S/m7-inventory.json`。

**補充（2026-12-07）**（controller 的決定）　修改清單加 `P/corridor/CorridorPageManager.java`：一般門選定與 D-28 要核對 current mapping 上的完整門、租約就緒與位置，這些判斷是它的私有成員（T5 草稿審查）。選一般門要先縮 ledger 再選：`withLedger(List.of(entry)).withSelection(selected)`；反過來會被 `Explore` 的建構子拒絕。

**補充（2026-12-07，T5 結案時）**（controller 的決定）　V06 的最後一句「`/reload` 之後點門，選中的候選與 reload 前 ledger 中的 entry 逐位元相同。」在本 task 驗：T7 還不能選一般門，`reload_keeps_frozen_explore_candidates` 只驗 ledger 逐位元不變；本 task 在同一案接上真點門與選定，比對選中的 entry。

**具名 RED**
- V05：`home_hold_rejects_others_with_message`（(1)）、`home_hold_owner_general_click_keeps_hold`（(2)）、`home_hold_released_on_root_low_then_general_select`（(3)）、`home_hold_timeout_releases`（(4)）、`home_hold_revalidation_failure_releases`（(5)）、`home_hold_milk_returns_all`（(6)）、`general_first_then_home_locked`（(7)）、`same_tick_general_clicks_single_selection`（(8)，另斷言 ledger 恰一筆）、`home_hold_reload_releases`（(9)）；
- spec 3.3 第 5 種放開：`home_select_write_failure_releases_hold`（`m7.select_failed`、保持未選定、其他人可以立即再點）；
- D-21（spec 3.2、7.4 情況一；歸 V05）：`general_select_write_failure_keeps_unselected`；
- D-28：`locked_message_only_in_explore_space`（M8 space 送「候選已鎖定。」；純 M7 走廊維持靜默 FAIL）；
- V13（HOME 鎖住的部分）：`root_off_locks_home_only`（A 斷電、停用、結構不完整三子情境：P1 點 HOME 收到 `root_unpowered`／`root_disabled`／`root_invalid`、占住解除，之後 P2 點一般門 checked SELECTED）、`root_unloaded_home_check_within_four_refs`；「一般門旅程完整走完」在 T10（`root_off_general_trip_completes`）；
- V14(b)（選門的部分）：`dead_root_unselected_home_locked_general_selectable`（移除 A 的紀錄後點 HOME 收到 `root_destroyed`、沒有 A 的票；一般門可以選定）；「選了照常走完」在 T11；
- 守門（[P-6]、技術席 I-1）：`general_selected_row_waits_until_branch`（一般門選定後全員回 exact 當站、lease 清空、runtime 與當站來源票已釋放、列停在 MEASURED；整段 A 的 `quantumchamber_home_root` 票數恆為 0；沒有任何 HOME 提交或 HOME 膜；另以 `LogCapture` 斷言整段沒有 `HomePassage`（`LOG_MARKER`）對這個 SID 的任何 WARN，同時涵蓋 COMMIT 類 WARN（「回程塌縮流程：提交 MEASURED→COLLAPSING 沒有完成」）與推進例外 WARN（「回程塌縮流程的推進丟出例外，下一個 tick 重試」，HomePassage:1493-1496），讓「拿掉 :216 第二段」的 mutation 被殺：拿掉之後 HOME 的 `commit` 會因沒有寫 Destination 被 validator 拒絕（留下 COMMIT WARN），或在 :310 建列時丟出（留下推進例外 WARN），取決於 T2 把 Destination 規則放在邊的檢查還是單列建構；兩種都讓列停在 MEASURED（推論，技術席新 M-1 與 fix2 窄審 M-1））。T10 把它改寫成 `general_selected_row_never_takes_home_path`；
- JUnit：`M7HomeFeedbackTest#exploreKeysPresentInBothLocales`。

**步驟**
- [x] S0：讀 spec 3.2～3.4、§6、D-8、D-10、D-21、D-28、D-29；Step 0 Minor。
- [x] S1：寫 V05(1)(2) RED（現行沒有占住），記 RED root；加占住狀態與提示，GREEN。
- [ ] S2：V05(3)～(6)、(9) 與 3.3 第 5 種的放開條件（每案一步）；需要擋票的案改擋 SELECT_CHECK 票（沿用 `HomeTicketFaultFixture`）。（不勾：成果已完成。V05(3)(4)(5)(9) 與第 5 種放開都有 RED 與 GREEN，它們的最後一步要選一般門，所以和 S3 在同一步轉綠，不是每案一步；V05(6) 是守門，一開始就通過，由 mutation a4 證明有用；擋票用既有的 `M7HomeSelectGameTests.Gate`。）
- [x] S3：V05(7)(8)、D-21：一般門選定邊與失敗語意；守門案。
- [x] S4：寫 `dead_root_unselected_home_locked_general_selectable` RED（現行靜默 FAIL）；SSM 借票前的 Dead 判斷，GREEN。
- [x] S5：D-28、V13。
- [x] S6：mutation（含 T3 追溯表指定給 T8 的 7 個點）、focused、凍結 pin、完整回歸。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| 占住期間仍受理一般門 | `home_hold_rejects_others_with_message` |
| A 檢查不是 READY 時不放開占住 | `home_hold_released_on_root_low_then_general_select` |
| M8 列選定寫出失敗時走 `failSession` | `general_select_write_failure_keeps_unselected` |
| 「候選已鎖定。」也送給純 M7 走廊 | `locked_message_only_in_explore_space` |
| 拿掉 `requestHomeSelect` 借票前的 Dead 判斷 | `dead_root_unselected_home_locked_general_selectable` |
| 選 HOME 的邊保留 Explore | `M7ExploreRecordTest#homeSelectEdgeMatchesM7EncodingBytes`、`general_first_then_home_locked`（讀回列的 RecordVersion） |
| `HomePassage` :216 拿掉第二段（一般門列進 HOME 支） | `general_selected_row_waits_until_branch` |
| CPM :1497、:1507、:1518、:1529，`MeasuredWorldSaveCheckpoint:56`，SRM :557，SSM :758 逐點改回 `Home.selection`（T3 追溯表；存活的要說明是等價，或移到 T15 讀碼） | `general_selected_row_waits_until_branch`（lease 沒有清空；:1518 是 runtime 與當站來源票沒有釋放） |

**focused**　`M7HomeFeedbackTest`、`CandidateLedgerServiceTest`；M7 段 `Select`、`Corridor`、`ExploreSelect`；`gates.ps1 -Mode M4NormalGameTest`。

**門檻**　production。

**commit**　`test(m8): HOME 占住與一般門選定 RED`（本機）→ `feat(m8): HOME 占住與一般門選定`。

### Task 9：UNIVERSE 終局：`HomeClosure` 收一般門列（T4 檔）；建 `ExploreDoor` 段

**規模** M｜**T4 檔** **是**（`HomeClosure.java`，依第 7 節 Q1）｜**審查** production 兩席；建段的 CI commit 一席｜**依賴** T8；**實作前** 須有 Q1 的同意；建段要等 Q2 同意

**前提**　依 [P-4]，T10 之前 `HomePassage` 不推進一般門列（:216 第二段 return）。本 task 的 GameTest 以 fixture 把一般門列推到 COLLAPSING、PASSAGE_READY，驗的只有 `HomeClosure`；實作時先以 `general_selected_row_waits_until_branch` 的同一個觀察確認 fixture 列沒有被 `HomePassage` 推進。

**新增**　`G/M7ExploreFixture.java`（以正式 journal 入口與邊，把一般門列推到 COLLAPSING、PASSAGE_READY；B 投影沿用 `M7HomePassageSupport`、`M7HomeCorridorGameTests.HomeEntry`，只讀使用）、`G/M7ExploreDoorGameTests.java`、`J/collapse/M7ExploreCloseDecisionTest.java`。

**修改**　`P/collapse/HomeClosure.java`：`decide` :164 起改用 `selected()`；`participantClose` :182、`onEntryStopped`、開服收尾 `startup` :131-137 與 `restartVerifies` :500-505 接受一般門列；`permanent()` :202-204 改用 `sealBlocksClose()`；:137、:504 改用 `sealIsUnreadable()`；一般門列的 CloseReason 只用 5.5 子集、不產生 `ROOT_*`；結案提示對一般門列用 M5 的 key（`m5.passage_closed`）。另 `S/m7-inventory.json`、`TM`。
建段的 CI commit（見 6.1）：`gametestSegments` 加 `ExploreDoor`（`M7ExploreDoorGameTests`）、`.github/workflows/build.yml`（`ExploreDoor` 的三個 step；:55、:177 的段名守門）、`S/ci-rule-check.ps1`（:36、:93）、`S/m7-ci-gametest.ps1`（只改註解）、`S/README.md`。

**補充（2026-12-08，T8 結案時）**（controller 的決定；來源是 T9 備稿與草稿審查 C0／I0／M5、T8 正式審查 C0／I0／M3）
- Step 0 獨立一筆 commit，案數、batch、tickLimit 不變：兩處 Javadoc 補 spec 7.4 的例外（`CandidateDoorInteraction`、`CorridorPageManager`）；選門各案核「原因只送點門者」；D-21 案在寫入失敗之後經過幾個 tick 再核。
- 修改清單另加 `S/README.md`（production commit 就改預期數字）與 testmod 的 `DoorWriteFault`（加「第一格門改變之前」的觀察點，讓每種 CLOSE 都驗到 latch 先於改門；不是 T4 檔）。
- `permanent()` 直接刪除，兩處呼叫改用 `HomeSessionRecord.sealBlocksClose()`。
- 「量子通道已關閉。」只在 PASSAGE_READY 的列結案時送，沿 M5、M7 的時機；PREPARE 期間關門與封存後的 RESTART_CLOSED 不提示。
- focused 另加 `M7ExploreSealAccessorTest`、`M7ExploreRecordTest`、原生 `restart` 族 4 列與 `ready-unreadable` 2 列，證明 M7 列在真正重啟下不變。
- 建段的 commit 在 focused 之前，完整回歸只在建段後的 pin 跑一次，兩筆一起 push（同 T7）。

**具名 RED（V21 的終局部分、V14(c)）**
- `M7ExploreCloseDecisionTest#generalReadyExpiryDecidesExpired`、`#generalReadyAllCrossedDecidesAllCrossed`、`#generalRowNeverRootStop`、`#sourceRowNeverCloses`、`#generalUnreadableAfterReadyRestartCloses`；
- `M7ExploreDoorGameTests.general_ready_expiry_closes_with_receipt`（CLOSE `EXPIRED`、收據 exact、列移除、B 門開）、`general_ready_all_crossed_closes`、`general_ready_restart_closed`（開服集合 fixture）、`general_close_latch_set_before_door_change`、`general_close_prompts_use_passage_closed_key`、`general_participant_close_and_entry_stopped_entries`（直接呼叫正式入口 `participantClose`、`onEntryStopped`）；
- V14(c)（守門：M7 既有行為，沒有收尾類的 `ROOT_DESTROYED` 案）：`home_selected_row_dead_root_closes_root_destroyed`（M8 列選 HOME → 移除 A 的紀錄 → `ROOT_DESTROYED` CLOSE、收據 exact；A 修復也不復活）。

**步驟**
- [x] S0：確認 Q1 已同意；讀 spec 5.5、D-5、M7 spec §5.3、§9.2；Step 0 Minor。
- [x] S1：寫 `M7ExploreFixture` 與 JUnit RED（現行 `decide` 對一般門列回 empty），記 RED root。（5 案中 4 案失敗；`sourceRowNeverCloses` 一開始就通過，是守門，由 mutation a10 證明有用。）
- [x] S2：`HomeClosure` 的謂詞與封存讀取，JUnit GREEN。
- [x] S3：寫 GameTest RED；提示 key 與結案路徑，GREEN；V14(c) 守門案。（GameTest 的 RED 和 S1 同一步取得，7 案中 5 案失敗；`general_participant_close_and_entry_stopped_entries` 與 V14(c) 一開始就通過，是守門，由 mutation 證明有用。提示沿用 M7 T7-2 的 `notifyClosed`，程式沒有改，這裡補案例與 mutation。）
- [x] S4：mutation（新類別暫放 `ExploreSelect`；focused 與完整回歸移到 S5 建段之後）。這筆 production commit 先不 push。（mutation 也在建段後的 `333b564` 跑，類別已在 `ExploreDoor`。）
- [x] S5：Q2 同意後，建 `ExploreDoor` 段的 CI commit：正例、`-Mutation drop`、`Final` 正例與缺 `ExploreDoor` 的負例；一席審查。之後在這個 pin 跑 focused 與完整回歸，兩筆一起 push，結案採計 CI commit 的同 SHA CI（它包含 production pin 的程式；理由見 6.1）。（focused 在建段的 `333b564`；完整回歸在 `24bfd1f`；同 SHA CI 採計只改測試的後一筆 `4cc78ba`，理由見變更紀錄。）

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| `decide` 改回 `h.selection() instanceof Selected` | `general_ready_expiry_closes_with_receipt`、`#generalReadyExpiryDecidesExpired` |
| `permanent()` 改回讀 `Home.SealedReason` | `#generalUnreadableAfterReadyRestartCloses` |
| 一般門列結案提示用 M7 的 key | `general_close_prompts_use_passage_closed_key` |
| 一般門列接受 `ROOT_*` | `#generalRowNeverRootStop` |

**focused**　新 JUnit、`M7CloseMatrixTest`；M7 段 `Main`（`M7HomeClosureGameTests`）、`Corridor`、`Passage`、`HomeDoor`、`ExploreSelect`（或 `ExploreDoor`）；`m7-home-probe.ps1 -DoorState ordinary`（13 列 close，驗 M7 列行為不變）。

**門檻**　production（S4）；CI commit 只改腳本與設定（S5）。同 SHA CI 採計 S5 的 CI commit。

**commit**　`test(m8): 一般門列終局 RED`（本機）→ `feat(m8): HomeClosure 收 UNIVERSE 一般門列` →（Q2 同意後）`ci(m8): 新增 ExploreDoor 段`。

### Task 10：UNIVERSE 旅程：準備、通道、跨越與當站門；建 `ExploreTrip` 段

**規模** L｜**T4 檔** 否｜**審查** production 兩席；建段的 CI commit 一席｜**依賴** T1、T9；建段要等 Q2 同意

**新增**　`G/M7ExploreTripGameTests.java`、`J/collapse/M7ExplorePassageDecisionTest.java`。

**修改**　`P/collapse/HomePassage.java`（:216 的第二段改成一般門支：commit 寫 Destination、RESOLVE 以 `CollapseTarget` 呼叫 `DestinationResolver`、WAITING／PREPARE 的閘門只看物理訊號（D-32）、PREPARE 每 tick「膜規則 → 當站權威 → 目的端」、權威 VALID 才提交 PASSAGE_READY、跨越以 `UniverseCrossing`、Crossed 與 playerdata、到達提示；SOURCE 列在 T12 之前仍停在 MEASURED；`owns` :1217 擴及 UNIVERSE 一般門列）、`P/collapse/{DestinationPreparer,UniverseCrossing,CollapseTarget}.java`（一般門列的 factory）、`P/collapse/OriginDoors.java`（D-15：擁有期間與攔截擴及一般門列）、`P/chamber/{ChamberPowerCoordinator,M7HomeFeedback}.java`（READY 比較器 15；Controller 互動送 `m8.controller_passage`，M7HomeFeedback :86 依列種類）、`R/lang/{zh_tw,en_us}.json`、`G/M7ExploreDoorGameTests.java`、`G/M7ExploreCorridorGameTests.java`（改寫 T8 的守門案）、`S/m7-inventory.json`、`TM`。
建段的 CI commit（見 6.1）：`gametestSegments` 加 `ExploreTrip`（`M7ExploreTripGameTests`）、`.github/workflows/build.yml`（`ExploreTrip` 的三個 step；:55、:177）、`S/ci-rule-check.ps1`（:36、:93）、`S/m7-ci-gametest.ps1`（只改註解）、`S/README.md`。

**補充（2026-12-07）**（controller 的決定）
- 修改清單加 `P/collapse/CollapseService.java`：`ready` 在提交之前的目的端檢查（預載再確認、`readyAuthorities` 收斂、投影 COMPLETE、NEW 的 discovery 仍 eligible、EXISTING 重驗；M5§10.2）抽成 `DestinationPreparer` 的一步，`HomePassage` 與 `ready` 共用；`ready` 的名稱與 descriptor 不變（`CollapseReadyHoldMixin`）。
- `HomePassage` 用自己的 `DestinationPreparer` instance（共用會被舊列的終局清理釋放票）；依 `preload` → 投影索引的退化檢查（M5§9.3，現在在 `CollapseService.prepareUniverse`）→ `project` 的順序呼叫；回過 `Step.Prepared` 之後同一段不再呼叫 `project`。
- 接上時核對傳給 `project` 的 world 就是目的宇宙（`HomePassage` 同時有 A、當站、目的地三個同座標的世界）。
- 一般門支不得借 A 的準備票：`HomeRootTickets.prepareStage` 只看狀態，會放行 COLLAPSING 的一般門列（T3 備稿）。
- 一般門列提交 COLLAPSING 要同時寫 Destination，用 `withExplore`；`withHome` 會以「目的地」拒絕。

**補充（2026-12-08，T8 結案時）**（controller 的決定；來源是 T10 備稿與草稿審查，反證後 C0／I2，其餘 Minor）
- **投影 ledger 的收斂**（草稿審查 Important）：T10 起一般門列自己寫 C 的投影；寫入未確認時若列離開 PREPARE（斷電退回 WAITING，或參與者關門凍結 CLOSE），沒有人負責重寫，本艙收不了尾，全服的投影艙也會被判成未核實。`HomePassage` 對一般門列每 tick 收斂一次（已確認時不做事），次序在 `HomeClosure` 之前。新增 2 個 GameTest，放 `ExploreTrip`。
- `general_prepare_power_loss_waits_then_resumes` 併驗 V21 的「期間外照一般門」（草稿審查 Important：原本沒有案驗）。
- `m8.controller_passage` 要真的送得出去（spec 第 10 節、V07）：外人按當站 Controller 被拒時送。修改清單另加 `P/chamber/{ChamberControllerBlock,ChamberSessionGateway}.java`、`P/superposition/SuperpositionSessionManager.java`；測試另加 `G/{M7ExploreFixture,M7HomeDoorGameTests}.java`（後者只加斷言）、`J/chamber/M7HomeFeedbackTest.java`、`S/README.md`。都不是 T4 檔。
- `ChamberPowerCoordinator`、`UniverseCrossing` 不必改；`OriginDoors` 只補 Javadoc。
- 目的端失敗暫時以 per-SID 退避重試，傳送無法回滾暫時記 ERROR、關閉通道、等到期，都不封存（[P-6]，T11 補）。
- 建段的 commit 在 focused 之前，完整回歸只在建段後的 pin 跑一次（同 T7）。

**交接**　本 task 的當站權威「持續失效」暫時只等待、不封存（[P-6]），T11 補。

**具名 RED**
- V07：`M7ExploreTripGameTests.b_to_new_c_full_trip`（Destination＝推導的 C、C 物化、discovery firstObserver、projection PENDING→COMPLETE、PREPARE 時 B 門 sealed 膜、READY 時 B 比較器 15 與 `m8.controller_passage`、C 同 XYZ／yaw／pitch、`m5.arrived_new`、Crossed checked 後才存 playerdata、A 方塊與容器不變、A 比較器 11、到期 CLOSE `EXPIRED`、收據 exact、B 門開）；
- V08：`existing_revisit_repairs_and_keeps_chest`；
- V13（走完的部分）：`root_off_general_trip_completes`（A 停用並拆一格牆、不供電，從 B 出發選一般門，旅程走完到 C、收尾）；
- V21：`M7ExploreDoorGameTests.general_prepare_participant_close_via_door`、`general_ready_participant_close_via_door`、`general_ready_power_loss_entry_stopped`、`general_ready_structure_invalid_entry_stopped`、`general_owned_door_refuses_outsiders`、`general_membrane_yields_to_doorway_entity`、`general_prepare_power_loss_waits_then_resumes`、`general_transfer_rollback_sends_transfer_failed`；
- 守門改寫：`M7ExploreCorridorGameTests.general_selected_row_waits_until_branch` 改名、改寫為 `general_selected_row_never_takes_home_path`（一般門選定後進一般門支：COLLAPSING 寫入 Destination；整段 A 的 `quantumchamber_home_root` 票數恆為 0；不套 HOME 膜、不呼叫 `moveToHome`）；
- JUnit：`M7ExplorePassageDecisionTest#gateIgnoresAuthority`、`#technicalWaitBlocksDestinationAndReady`。

**步驟**
- [x] S0：讀 spec 5.1、5.3、5.4、D-4、D-15、D-30、D-32；Step 0 Minor。（T9 的 Minor 已在 T9 收完，沒有 Step 0 commit。）
- [x] S1：寫 JUnit、V07 與改寫後的守門案 RED，記 RED root。
- [ ] S2：一般門支的 commit、RESOLVE、WAITING（每段一步，跑 JUnit）。（不勾：成果已完成，但三段在同一步寫完、只跑一次，JUnit 1 案轉綠、GameTest 前進到下一個失敗點，不是每段一步。）
- [x] S3：PREPARE 與目的端（呼叫 T1 元件）、膜。
- [ ] S4：READY、跨越、Crossed、到達提示；V07、守門案 GREEN。（不勾：成果已完成，守門案在這一步轉綠；V07 要等門的擁有期間生效、外人按 Controller 才會被拒，所以在 S5 才轉綠。）
- [ ] S5：V08、V13 走完；門的擁有與攔截（`OriginDoors`）；V21 各案（每案一步）。（不勾：成果已完成；V08、V13 在 S4 就轉綠，V21 各案在 PREPARE、READY、門的擁有三步分批轉綠，不是每案一步。）
- [x] S6：mutation（新類別暫放 `ExploreDoor`；focused 與完整回歸移到 S7 建段之後）。（34 項在建段後的 `9874eff` 跑；審查修正另加 4 項、重跑 2 項。）
- [x] S7：Q2 同意後，建 `ExploreTrip` 段的 CI commit：正例、`-Mutation drop`、`Final` 正例與缺 `ExploreTrip` 的負例；一席審查。之後在這個 pin 跑 focused 與完整回歸。（建段之後另有兩筆修正，focused、建段定向、完整回歸與同 SHA CI 都在最終 pin `3a5dbdf`。）

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| 一般門列的跨越改呼叫 `moveToHome` | `b_to_new_c_full_trip` |
| :216 第二段改回讓一般門列進 HOME 支 | `general_selected_row_never_takes_home_path` |
| 權威技術等待時仍提交 PASSAGE_READY | `#technicalWaitBlocksDestinationAndReady` |
| 閘門加回「權威 VALID」 | `#gateIgnoresAuthority` |
| `owns` 不含一般門列 | `general_owned_door_refuses_outsiders` |
| 已有同艙 COMPLETE 時仍走 FIRST_WRITE | `existing_revisit_repairs_and_keeps_chest` |

**focused**　新 JUnit、`M7HomePassageDecisionTest`；M7 段 `Passage`、`HomeDoor`、`ExploreSelect`、`ExploreDoor`；`gates.ps1 -Mode M5GameTest`（T1 元件的另一個呼叫者）。

**門檻**　production（S6）；CI commit 只改腳本與設定（S7）。

**commit**　`test(m8): 一般門旅程 RED`（本機）→ `feat(m8): 從當站經一般門前往下一個宇宙` →（Q2 同意後）`ci(m8): 新增 ExploreTrip 段`。

### Task 11：當站權威分層與封存（UNIVERSE）、同艙一次一趟、旅程中的 Dead Chamber

**規模** M～L｜**T4 檔** 否｜**審查** 兩席｜**依賴** T10

**修改**　`P/collapse/HomePassage.java`（一般門列的封存：`sealReason` :856、`seal` :875、`retrySeal`、`sealCommitted` :929、`sealedLog` :953、`remindAtStartup` :1266、`PendingSeal` :1504 改成 `sealCause()` 的聯集型別或依版本分兩支；:809-814、:858-860、:880、:931-937、:992、:1258-1262、:1299 依 spec 7.1；PREPARE 與 READY 的持續失效封存；目的端回傳的封存原因寫成 `ExploreSeal`；可重試與重啟限定的重試；D-33：重啟限定封存的重試只因技術等待不提交，VALID 或持續失效都 checked SEALED→COLLAPSING，回 COLLAPSING 後登記當站來源票的 owner（比照 :1016、:1065-1066））、`G/M7ExploreTripGameTests.java`、`J/collapse/M7ExplorePassageDecisionTest.java`、`S/m7-inventory.json`。不改 `P/chamber/ChamberPowerCoordinator.java`：權威正常的封存是 11；當站權威失效而封存時依第 10 節為 0（spec E-5；原寫「封存時比較器 11」，2026-12-08 T12A 寫入時改寫）。

**補充（2026-12-07）**（controller 的決定）　PASSAGE_READY 之後只寫當站權威的三種原因或 `TRANSFER_RECOVERY_REQUIRED`：validator 不限制 READY 之後的原因（spec 7.3 沒有這條），但曾 READY 的列帶著通道時間，回不了 COLLAPSING（該狀態不得有通道時間），結案又只接受 AUTHORITY_UNREADABLE；寫了目的端原因就既不能重試也不能結案，會一直佔住艙。由本 task 的測試守住。

**補充（2026-12-08，T8 結案時）**（controller 的決定）　新增 `G/M7ExploreSealGameTests.java`（封存 8 案，放 `EntryTrip` 段）；focused 加 `EntryTrip`。

**具名 RED**
- V15（UNIVERSE）：`projection_conflict_seals_permanent`、`existing_disabled_catalog_seals_ineligible`、`prepare_entry_ledger_mismatch_seals_permanent`、`writer_fault_seals_retryable_then_recovers`、`permanent_general_seal_releases_root`（A 停用＋LOW → A 為 OFF、可拆，B 仍 COLLAPSE 11）、`waiting_authority_invalid_seals_on_entry`、`unreadable_seal_then_invalid_becomes_permanent_after_restart`（開服集合 fixture）；
- V12：`one_trip_per_chamber_during_b_to_c`；
- V14：`dead_root_selected_general_trip_completes`（(a)）、`dead_root_unselected_general_trip_completes`（(b) 的走完：走廊中移除 A 的紀錄，選一般門，旅程照常走完）、`after_dead_trip_no_departure`（(d)）；
- JUnit：`M7ExplorePassageDecisionTest#technicalWaitDoesNotSeal`、`#persistentFailureSeals`、`#restartRetryCommitsOnPersistentFailure`。

**步驟**
- [x] S0：讀 spec 5.6、D-14、D-32、D-33、M7 v1.6 D；Step 0 Minor。（Step 0 是 `816cb20`，只改測試：fix2b 審查的兩個 Minor，並刪掉重複的 `generateStation`；T10 的 Minor 已在 T10 收完。）
- [x] S1：寫 JUnit 與 `waiting_authority_invalid_seals_on_entry` RED（T10 的暫時狀態只等待），記 RED root。（`gate-m8-t11-s1a-M7ExplorePassageDecisionTest-47590d75…` 新 4 案與 `gateIgnoresAuthority` 以斷言失敗；`gate-m8-t11-s1a-red-13a0ab69…` 停在 NOT_SEALED；commit `b27df41`。）
- [ ] S2：`HomePassage` 封存簽章依版本分派（每個方法一步）。（不勾：成果已完成，但各方法在同一步改完、只跑一次 JUnit（`gate-m8-t11-s2a-M7ExplorePassageDecisionTest-66d002f0…`，`persistentFailureSeals` 改在 PREPARE 那一行失敗），不是每個方法一步。）
- [x] S3：PREPARE／READY 的持續失效封存；目的端封存原因。（先只套測試：`gate-m8-t11-s3t-red-5f213e28…`、`gate-m8-t11-s3t-red-trip-2e7f7723…` 各案依預測的原因失敗；整步之後 `gate-m8-t11-s3a-3fd01b7c…`、`gate-m8-t11-s3a-trip-3bf85474…` 通過。）
- [x] S4：重試（可重試、重啟限定、D-33）；V15 其餘案。（`gate-m8-t11-s4t-red-e4ae0e7f…` 依預測失敗，`gate-m8-t11-s4a-cb70a948…` 通過；JUnit 9／9，`gate-m8-t11-s4a-M7ExplorePassageDecisionTest-00cd9ca6…`。）
- [x] S5：V12、V14。（4 案是既有行為的守門，一開始就通過（`gate-m8-t11-s5a-d8e4af88…`），沒有 RED；鑑別力由 mutation b4、a18、a19 證明。）
- [x] S6：mutation、focused、凍結 pin、完整回歸。（都在 `71e6075`：mutation 34 項 41 次全部以指定原因殺掉，SDD `t11/muts.out`（`gate-m8-t11-mut-*` 41 個）；focused：`m8-t11-f-71e6075c` 與 `gate-m8-t11-f-*`；完整回歸見 M8 note 的 T11 結案節。）

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| 重啟限定重試要求權威 VALID（M7 `unreadableRetry` :1039-1045 的行為） | `unreadable_seal_then_invalid_becomes_permanent_after_restart`、`#restartRetryCommitsOnPersistentFailure` |
| 技術等待也封存 | `#technicalWaitDoesNotSeal` |
| 永久封存的一般門列不放行 A 解除 | `permanent_general_seal_releases_root` |
| `globalChamberBusy` 漏看 RecordVersion 3 列 | `one_trip_per_chamber_during_b_to_c` |

**focused**　新 JUnit、`M7SealReleasePredicateTest`；M7 段 `HomeDoor`（M7 的封存案）、`ExploreTrip`；`m7-home-probe.ps1 -Family transfer`（M7 的封存列）。

**門檻**　production。

**commit**　`test(m8): 當站權威封存 RED`（本機）→ `feat(m8): 一般門列的權威分層與封存`。

### Task 12：SOURCE（留在當站）

**規模** M｜**T4 檔** 否｜**審查** 兩席｜**依賴** T11

**新增**　`G/M7ExploreSourceGameTests.java`、`J/persistence/M7ExploreSourceFinishTest.java`。

**修改**　`P/collapse/HomePassage.java`（SOURCE 支：準備階段、當站權威、per-SID 退避 200→12000 ticks、收尾「改門 → `ChunkSaveCheckpoint` → 同 tick 再確認 → SOURCE finish」、重做（只看已載入、結構合法）、SOURCE 的封存與 AUTHORITY_UNREADABLE 重試、重試回 COLLAPSING 後登記當站來源票的 owner（spec 5.2、5.6）；新巢狀 `HomeSourceProof`）、`P/persistence/SessionRecoveryState.java`（新 `finishHomeSource(MinecraftServer, HomeSessionRecord, HomePassage.HomeSourceProof)`，條件照 spec 5.2；RESTORED、QUARANTINED 沿 `terminateHome` 的處置）、`S/m7-inventory.json`、`TM`。

**補充（2026-12-07）**（controller 的決定）　加 SOURCE 的移除入口時，重驗 `CorridorPageManager.settleConfirmedHomeMeasuredRelease` 的前提（「已選定的列只經 `terminateHome` 移除」）。原列的「SRS :833 改回 `Home.selection`」mutation 是等價的，已移除（T3 規格席 M-1）。

**補充（2026-12-08，T8 結案時）**（controller 的決定）
- `M7ExploreSourceGameTests` 放 `Passage` 段；focused 加 `Passage`。
- 4 處 spec 字句勘誤：使用者 2026-12-08 選「4 處都同意（建議）」，原文見 M8 note「使用者裁示：投影艙出現時的粒子與佔位致死（2026-12-08）」節第 4 題。已寫入 spec 修訂節 E-3～E-6（2026-12-08），T12 照這 4 點實作：
  - (a) V15（SOURCE）(1) 的時點：原寫「全員回 B 之前」，正式旅程走不到，已改成「全員已返還當站、閘門還沒成立時」（E-3）；
  - (b) 3.2 與 :807 補「還沒返還的參與者被凍結，看不到『候選已鎖定。』」（E-4）；
  - (c) 5.6 的比較器 11 補「當站權威失效而封存時依第 10 節為 0」（E-5）；
  - (d) 5.2 補「提交塌縮時也送一次 `m5.collapsed`」（E-6）。

**寫出阻擋的注入方式（規格席 M-2、fix1 窄審兩席的 Important）**　spec V09 允許 (a)、(b) 擇一。本計畫只用 (a)「每次 checked 寫出都在寫出前失敗，移除回 RESTORED」：
- 以既有、非 T4 檔的 flush 探針注入：`M5GameTestSupport.installFlushProbe`（:141-145，同 package）安裝 `M5TestHooks.FLUSH_PROBE`，由 `SessionJournalWindowFaultMixin` 在 `SessionRecoveryState.flush` 開頭呼叫（`M5TestHooks.beforeJournalFlush` :166-172）。
- 探針只對這個 SOURCE 列的移除丟出：檢查這次 flush 的 journal，只有在這個 SID 已不在 current、但仍在 flushed（也就是這次寫出是它的移除）時丟例外；同一個 server 的其他寫出照常。
- 探針在寫出之前丟出，沒有任何寫出，pending 維持 null，移除回 RESTORED（推論；S1 以 RED 確認）。原生存檔不經 `flush`，不受影響。
- 「解除寫出阻擋」就是移除探針。不用 (b)，所以不需要解除 `pendingRestartRequired` 的 hook，也不加 production 接縫；不使用 `M7NativeSaveFault`（它讓寫出結果不明、留下 pending，屬 7.4 情況二，不是 (a)）。

**具名 RED**
- V09：`M7ExploreSourceGameTests.source_closes_door_checkpoint_then_removes`（`m5.collapsed`、allocation／catalog／discovery／projection 位元組不變、沒有收據、B latch 為假；斷電時停在 WAITING，恢復供電後原參與者出入艙就收尾）、`source_removal_rejected_backs_off`（N ticks 內 `ChunkSaveCheckpoint.save` 次數受退避上限限制、同原因 WARN 恰一則）、`source_redo_without_power_and_participants`（門已改成一般開門之後參與者離艙、當站斷電，再移除 flush 探針，退避期滿後完成移除）；
- V15（SOURCE）：`source_authority_invalid_seals_permanent`、`source_technical_wait_neither_seals_nor_closes`、`source_unreadable_retry_without_participants`（重試回 COLLAPSING 後，當站來源票的 owner 已登記）；
- JUnit：`M7ExploreSourceFinishTest#staleOrWrongTickProofRejected`、`#legacyEntriesRejectSourceRow`（`finishHomeReturn`、`terminateHome`）、`#conditionsRequireCloseIntentNoneAndSettled`。

**步驟**
- [x] S0：讀 spec 5.2、D-5、D-31、D-32、D-33、7.4；Step 0 Minor。（Step 0 是 `c459da3`：T11 審查的 Minor，清單在 M8 SDD `t12/step0-from-t11.md`。其中 `PRODUCTION-02` 改行為，RED 是 `gate-m8-t12-s0-red-gt-6fab76a7…`（SEAL_WRONG）與 `gate-m8-t12-s0-red-j-M7ExplorePassageDecisionTest-61b87c47…`，mutation s0a～s0c 都殺掉。）
- [x] S1：寫 JUnit RED（沒有 SOURCE finish 入口），記 RED root；加入口與 proof，GREEN。另寫 `source_removal_rejected_backs_off` 的注入部分，以 RED 確認 flush 探針下的移除回 RESTORED、journal 的 pending 維持 null；不成立時停下問 controller。（JUnit RED `gate-m8-t12-s1-red-j2-M7ExploreSourceFinishTest-4dea6e50…` 3／3 以斷言失敗，退避案 `gate-m8-t12-s1-red-gt-7a9c79c3…` 以 INJECTION_WRONG 失敗；加入口之後 `gate-m8-t12-s2-gt-b802faca…` 確認移除回 RESTORED、pending 為 null。第一次的 `gate-m8-t12-s1-red-j-M7ExploreSourceFinishTest-57097f4b…` 因草稿以 NEW 列寫 journal 被 validator 拒絕而失敗，改用 EXISTING 列，原 root 保留。RED commit `35b6a84`。）
- [x] S2：寫 `source_closes_door_checkpoint_then_removes` RED；準備階段與收尾，GREEN。（只套測試 `gate-m8-t12-s3-tests-gt-2e02ca4e…` 以 SOURCE_NOT_COMMITTED 失敗，整步 `gate-m8-t12-s3-gt-1d1e8d84…` 收尾案通過；SDD 的步驟編號比本計畫多一步。）
- [x] S3：退避、重做（以 flush 探針注入，移除探針即解除）。（`gate-m8-t12-s3-gt-1d1e8d84…` 退避案以 SAVED_TOO_OFTEN 失敗，只套測試 `gate-m8-t12-s4-tests-gt-84b2ca33…` 重做案以 FAILED_STEP_WRONG 失敗；整步 `gate-m8-t12-s4-gt2-353d5f69…` 三案通過。第一次整步 `gate-m8-t12-s4-gt-9646b8ef…` 因測試把等待的起點挪成負數而失敗，只改測試，原 root 保留。）
- [x] S4：SOURCE 的封存與 AU 重試、owner 登記。（只套測試 `gate-m8-t12-s5-tests-gt-ebbeb7db…`：封存案 REJECTED_SEAL_NOT_PAUSED、重試案 NOT_SEALED，等待案一開始就通過（見 M8 note 的 T12 小節）；整步 `gate-m8-t12-s5-gt-01daf1c4…` 三案通過。feat `379d976`。）
- [x] S5：mutation、focused、凍結 pin、完整回歸。（mutation 40 個、44 次全部以指定原因殺掉（SDD `t12/muts.out`）；focused 在 `379d976` 全 PASS（`m8-t12-f-379d976b/`、`gate-m8-t12-f-m5-3581ff66…`）；同 SHA CI 48111645225 attempt 1 全 success。`379d976` 的完整回歸 `run-all-ebeec401…` 失敗於 M2 `native_experience_orb_crosses_seam_and_returns_before_cleanup_windows`（30 秒牆鐘逾時，tick 不慢，不符變慢逾時重跑條件），單跑兩次通過，原判保留；使用者 2026-12-09 09:16 選 (b)，以含 T12 程式的 `bb4634a`、`b10f596` 完整回歸 PASS 代替（`bb4634a` 是 `run-all-98284c41…`，`b10f596` 是 `run-all-b062fbe2…`；比照 T2 併入 T3、T4）。）

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| 移除被拒時不記退避 | `source_removal_rejected_backs_off` |
| 重做要求即時供電 | `source_redo_without_power_and_participants` |
| SOURCE finish 接受舊 proof | `#staleOrWrongTickProofRejected` |
| 先移除再改門 | `source_closes_door_checkpoint_then_removes`（事件順序） |
| SOURCE 的 AU 重試要求原參與者進艙 | `source_unreadable_retry_without_participants` |

**focused**　新 JUnit、`M7HomeJournalTest`；M7 段 `HomeDoor`、`ExploreDoor`；`gates.ps1 -Mode M5GameTest`（M5 的 SOURCE fast path 不變）。

**門檻**　production。

**commit**　`test(m8): SOURCE 收尾 RED`（本機）→ `feat(m8): 留在當站的 SOURCE 收尾`。

### Task 12A：投影艙第一次出現的粒子與佔位致死（V23、V24）

**規模** M｜**T4 檔** 否｜**審查** 兩席｜**依賴** T12；spec「修訂」節（R-1～R-5、E-3～E-6）已採用

使用者 2026-12-08 裁示，排在 T12 之後。從原艙出發與從投影艙出發都套用；兩者都經 `DestinationPreparer.project`，所以只改一處。

本 task 引用的程式行號：
- 以 `3dc04b4` 為準，它的 `src` 與 `3a5dbdf` 相同；這和第 0 節的 `efef17c` 基準不同，特此標明。
- T11 的 `71e6075` 已改動部分 testmod 檔，例如 `M7ExploreDepartureGameTests` 的 :570-573 已位移到 :572-575。
- S0 以 T12 的實際 pin 重核。
- 設計依據見 SDD `t12a/design.md`，不是 spec 檔 `…-m8-continuous-travel-design.md`。

**新增**　`P/collapse/ProjectionArrival.java`、`J/collapse/M7ExploreArrivalTest.java`。

**修改**

- `P/collapse/DestinationPreparer.java`，`project` 的第一次寫入：
  - **寫入之前** Controller 不在時，先等預載範圍的 entity storage（`ChunkSaveCheckpoint.ready`），位置在 PENDING 確認之後。
  - **寫入之前不在、寫入之後在**，才呼叫 `ProjectionArrival.arrive`，而且要在判斷寫入結果之前。重做時寫入之前就有 Controller，所以不致死。
  - 死者名單放在 `SessionProgress`，由 `arrive` 每死一人就立即加入。不放 `SegmentProgress`，因為寫入或 checkpoint 失敗時，整段進度會被丟掉。
  - `ChunkSaveCheckpoint.save` 成功之後、`verify` 之前，呼叫 `ProjectionArrival.savePlayers`。
  - `SessionProgress` 另加 WARN 去重用的 `warnings`。
  - Javadoc（`3dc04b4` :168-170）的「同一個 tick 內，checkpoint、這次驗證與 COMPLETE 的寫入之間沒有任何遊戲邏輯執行」改成「……之間只存第一次出現的死者的 playerdata，不改世界」，結論不變。
- `P/collapse/ProjectionWriter.java`：只有「第一次寫入、而且 Controller 還不在」時跳過玩家檢查；其他情況照舊排除旁觀者。簽章、寫入順序、`Status` 都不變。
- `R/lang/{zh_tw,en_us}.json`：`death.attack.quantumchamber.projection`。
- 測試：
  - `G/M7ExploreTripGameTests.java`：加 1 案。
  - `G/M5UniverseProjectionGameTests.java`：改 4 案。
  - `G/M5UniversePassageGameTests.java`：等待原因的白名單加一條。分類依據：第一次出現改成在寫入之前等 entity storage，checkpoint 之前的同類等待在第一次出現時就不再發生；新原因仍是有界的載入等待，不是新增的容許。
  - `G/M5CollapseDiskEvidence.java`：加一個讀 playerdata 生命值、物品與修改時間的小 helper，比照 `playerDimension`，兩案共用。
  - `G/M7ExploreDoorGameTests.java`：只改 `prepare` 的註解。
  - `S/m7-inventory.json`、`S/README.md`。

**不改**　`CollapseService`、`HomePassage`、`ChunkSaveCheckpoint`、`ChamberGlowEmitter`、`.github/workflows/build.yml`（M5 的案名與 60 案不變；`ExploreTrip` 段已經有了）。不加 mixin、相依、存檔欄位、damage_type 或設定。

**`ProjectionArrival` 的內容**

- `arrive(CollapseTarget, ServerWorld, Collection<UUID> killed)`：外層包 try/catch，不往外丟；每個實體各自攔 `RuntimeException`、記 WARN，其他照常。依序：
  1. 取樣範圍內還活著的玩家，含創造與旁觀。
  2. 以 `iterateEntities()` 過濾 bbox（先複製成清單），非玩家實體先 `Clearable.clear` 再 `discard`。之後再找一次，直到沒有新的為止，最多 4 輪；超過就記 WARN，繼續往下做。
  3. 記下附近還在的實體。
  4. 逐一致死，每人依序：
     - 傳送尚未確認的，先 `onTeleportationDone()`；
     - 以 `generic_kill`、`Float.MAX_VALUE` 呼叫 `damage`，死亡訊息由 `DamageSource` 子類別覆寫；
     - 在這個人處理的 `finally` 裡，只要 `isDead()` 就把 UUID 加進 `killed`。這樣 `damage` 在他死後才丟出例外時，也記得到；
     - **死後**才 `closeHandledScreen()`，並對 `playerScreenHandler` 呼叫 `onClosed`。游標與合成格的物品因此走原版死者的 `dropItem` 分支。（實作改用 `onHandledScreenClosed()`（不送 CloseScreen），controller 核可（T12A 審查 PRODUCTION-01，2026-12-09）。）
  5. 新出現的非玩家實體一律移進 interior、速度歸零，不分種類。
  6. `effects`。
  7. 有人死、或有實體被移除時，記一則 INFO，帶 session、艙、目的地、選門者、死者與移除數。
- `savePlayers(MinecraftServer, SessionProgress, UUID sid)`：
  - 先取出名單並清空，再逐人以 UUID 找目前在線的玩家；
  - 每人用 `CollapseService.sideEffect` 存，比照 `PassageService.saveCrossedPlayerData`：失敗只記 WARN、依原因去重，不重試、不往外丟；
  - 名單不持久化。
- 範圍是 7×7×7 內縮 1.0E-5。
- 每一則 log（含 debug）的第一個參數都是 `LOG_MARKER`（`CollapseLogMarkerGuardTest` 會檢查），不要照抄 `ChamberGlowEmitter` 的寫法。
- `inside(Box, Vec3d, width, height)`：純函式。
- `effects(ServerWorld, ChamberFrame)`：出現時的特效只寫在這裡，這次只有粒子；之後加音效也只改這裡。

**具名 RED**

- **V23**：`M7ExploreTripGameTests.first_arrival_kills_everyone_inside_and_keeps_their_items`（batch `m7_home_explore_trip_arrival_windows`，`tickLimit` 3400）。
  - **fixture**：C 是已發現、本艙沒有投影的 EXISTING 宇宙。依序：
    1. 以 `M7HomeEntryTicketGameTests.pregenerate` 同步生成艙體 chunk 周圍半徑 2 的範圍。
    2. 以 `M5GameTestSupport.forceProjectionChunks` 取強制票（entity ticking；hooks 收尾時解除）。`holdBTicking` 只涵蓋 Controller 那一個 chunk，不夠用。最多等 100 tick，讓艙體每個 chunk 的 `shouldTickEntity` 成立；逾時是前提失敗 `C_NOT_TICKING`。
    3. 清空範圍附近並鋪地板。以 `holdEntityStorage` 保留 C 的預載範圍；以 `installChunkCheckpointProbe` 裝上 C 的 checkpoint 探針（見 `DEATH_NOT_SAVED`）。
    4. 從 B 出發、選門。等到保留生效、而且 B 門是 sealed 膜，才擺人與實體。
  - **人**：
    - **甲**（生存）：
      - 站在側牆那一格的外側那一半，面朝外；
      - 抗性 V，副手拿不死圖騰，5 級經驗；
      - 背包 36 格全滿：鑽石 5 顆占一格，其餘 35 格各放 1 個泥土；游標上 1 個地獄之星；
      - 以 visitor 建在 A，**直接用 `player.teleport` 跨世界送到 C，不確認、之前也不經過 `place`**（同一世界內的 teleport 不會進入傳送中狀態）；
      - 進入 C 之後，以 `setOnGround(true)` 加 `addShoulderEntity` 讓左肩站一隻鸚鵡（`setShoulderEntityLeft` 是 protected，叫不到）。
    - **乙**（創造）：坐在範圍內的船上，帶 3 個金錠。
    - **丙**（旁觀）：先移動，再改成旁觀；帶 3 個綠寶石，游標上 1 顆終界珍珠。
    - **丁**（生存）：門外 2 格，用來核粒子與撿東西。
    - **戊**（生存）：另一側牆外，local x＝7.3，bbox 剛好貼著外殼的外側面。
  - **實體**：
    - 豬：`setAiDisabled`、`setNoGravity`，離邊界 1 格以上；
    - 地上的煤炭；
    - 箱子礦車：裝鐵錠，中心在後牆外 0.4 格（local z＝7.4），bbox 跨進範圍，`setNoGravity`；
    - 跨邊界的盔甲座、只貼著邊界的盔甲座，兩座都 `setNoGravity`；
    - 放開保留的同一個 callback 裡，再放一隻生命值 0、大小 4 的史萊姆。
  - **進行方式**：
    - **全案只有一條 tick 鏈**；丁的 `playerTick()` 也接在這條鏈上，不另外並行排 callback。
    - 同一條連線的封包一次讀出全部再分類（`drainOutbound` 會丟掉其他型別）。
    - 粒子封包只認 dust transition 與 `END_ROD` 兩種。
  - **先守 25 tick**：鸚鵡要上肩超過 20 tick，原版才會放下它。之後在同一個 callback 依序：
    1. 斷言甲的 `isInTeleportationState()` 為真，否則是前提失敗 `TELEPORT_CONFIRMED`；
    2. 放史萊姆；
    3. 放開保留。
  - **marker**：
    - `ARRIVED_BEFORE_ENTITIES`：守的 25 tick 裡，每個 tick 都要成立：
      - 218 個不變量 cell 都還不是投影的方塊；
      - 人都活著；
      - 實體都在：豬沒有被移除、bbox 仍與範圍相交；礦車的中心仍在範圍外、bbox 跨進範圍；
      - 丁沒有收到那兩種粒子。
    - 以下在放開之後的**第一個 callback（T+1）**核：
      - `NOT_KILLED`：甲、乙、丙都死亡，死亡封包是本片的 key。
      - `OUTSIDER_HIT`：丁、戊都活著、沒有移動；只貼著邊界的盔甲座還在。
      - `ENTITY_LEFT`：
        - 範圍內沒有豬、船、礦車、煤炭、任何史萊姆，也沒有跨邊界的盔甲座；
        - **整個預載範圍內沒有鐵錠的 ItemEntity**。
      - `NO_PARTICLES`：丁收到 dust transition 與 `END_ROD` 的封包。
      - `NO_RECORD`：以 `LogCapture` 核 INFO 恰一則，帶這個 session、艙與三名死者，不含丁與戊。
      - `DROPS_LOST`（第一次）：
        - 物品依種類加總數量，不追蹤個別實體（物品會合併）。範圍外擴 4 格內，下列種類的每個 ItemEntity，bbox 都完整在 `interiorBox` 內，總數分別是：鑽石 5、圖騰 1、泥土 35、地獄之星 1、金錠 3、終界珍珠 1；
        - 這些 ItemEntity 的水平速度都是 0。正確做法歸零之後只受重力，水平速度乘上摩擦仍是 0；
        - 範圍外擴 4 格內的經驗球都在 `interiorBox` 內，總經驗值是 35（甲 5 級，`getXpToDrop` 是 5×7）。原版會把同值的球併成一顆、只加計數，所以每顆以 NBT 的 `Value`×`Count` 計；
        - 鸚鵡活著，bbox 完整在 `interiorBox` 內。**核完立即 `setAiDisabled(true)`**，之後不再核它的位置：鸚鵡的 `FlyOntoTreeGoal` 會讓它飛出開著的門；
        - 沒有綠寶石的掉落物。
      - `DEATH_NOT_SAVED`：
        - 探針的 `observe` 在第一次出現那次 checkpoint 的開頭讀三人的 playerdata：都**不是**死亡狀態（檔案不存在或生命值大於 0）；
        - T+1 時三人都是生命值 0，甲沒有鑽石。
        - 第一次出現與 checkpoint 在同一個 END_SERVER_TICK 內，autosave 排在 END_SERVER_TICK 之前，所以中間不可能插進一次 autosave，這是確定性的檢查。
    - `NOT_READY`：T+1 之後以 `M7ExploreFixture.awaitReady` 等這一列進 PASSAGE_READY、當站門是 passable 膜。
    - T+1 之後 60 tick：
      - `DROPS_LOST`（第二次）：**只核物品**。上列六種物品的總數仍完整在 interior；每個 ItemEntity 的 `getItemAge()` 都至少 60，`cannotPickup()` 為 false。鸚鵡與經驗球不在這一次核；
      - 丁移到甲的掉落物上，每 tick `playerTick()` 一次，最多 20 tick，要撿到鑽石與地獄之星。
    - `MODE_CHANGED`：
      - 乙、丙以真重生封包重生，照 `M7ExploreDepartureGameTests:570-573` 取新的玩家實體並登記移除；
      - 兩人的模式都不變；
      - 丙的 3 個綠寶石在身上，終界珍珠不在身上（它照原版掉出，已在 interior 核過）。
  - 最後由參與者關門結束這一趟，CLOSE 的 Phase 是 PASSAGE。
- **V24**：
  - `M5UniverseProjectionGameTests.prepare_waits_while_another_projection_write_is_unconfirmed`：
    - 擋住第一次寫入的方法改用 `holdEntityStorage`；創造模式的 Q 帶 5 顆鑽石，留在原地；
    - 原斷言保留；
    - 加 `aliveWhileWaiting`、`killedAtFirstArrival`、`dropsInside`。
  - `….prepare_waits_for_a_player_in_the_destination_volume_and_warns_once_after_six_hundred_ticks`：
    - fixture 先寫 PENDING 並登記，再放好 Controller，記下它的 block entity；
    - `nothingWrittenWhileBlocked`（基準 :974）與 `stillOneWarnWhileBlocked`（:980-981）裡的「Controller 不在」子句，都改成「Controller 的 block entity 仍是 fixture 放的同一個 instance」；
    - 其他斷言保留，另加 `neverKilledOnRedo`。
  - `….projection_writer_waits_for_players_and_repairs_only_the_invariant_cells`：
    - `controllerAbsentBefore`（:298）留在原處，仍在放舊 Controller 之前核 ABSENT；
    - 放帶舊身分 Controller 的那幾行（:305-312，含 `staleControllerHasAnIdentity`）移到 :298 之後、:299 的快照之前；同時在範圍內放一位旁觀者 S；
    - `firstWriteBlockedByQ` 改成 `blockingPlayers` 恰是 `List.of(Q)`，S 不在裡面；
    - `nothingWrittenWhileBlocked` 不變（快照已包含舊 Controller）；
    - Q 離開、S 仍在範圍內時，`firstWriteAfterQLeft`、`existingControllerRewrittenWithADefaultBlockEntity`、`controllerPresentAfter` 照舊；
    - 之後 S 離開範圍，第 2～5 步不變。
  - `….projection_write_failure_seals_then_retries_after_the_backoff_over_its_own_pending`：
    - 原斷言保留；範圍以 `forceProjectionChunks` 保持載入；加兩名創造玩家與一個 checkpoint 探針；
    - Q 帶 5 顆鑽石，第一次寫入時站在範圍內。封存當下核 `killedBeforeSealing`：已死、鑽石在 interior；
    - 重試之前，以 `playerTick()` 把 Q 推進到移出世界。測試玩家不會自己走完死亡流程，屍體會一直擋住重做；
    - Q2 在封存之後走進範圍。重試進入 PREPARE 之後 10 tick，核 `redoWaitsWithoutKilling`：Q2 活著、沒有移動、Controller 的 block entity 沒有換、還沒準備完成。Q2 離開之後才完成；
    - `deathSavedAfterRetry`：探針記下成功那一次 checkpoint 開頭的牆鐘時間。下一個 callback 核：磁碟上 Q 的 playerdata 生命值是 0、沒有鑽石，而且修改時間不早於那個時間。
      - 這段期間可能發生 autosave，但 autosave 都在那次 checkpoint 之前，或在下一個 callback 之後；
      - autosave 先存玩家、後存世界，和探針之間至少隔一次全伺服器存檔，毫秒精度足夠。
- **JUnit**：
  - `M7ExploreArrivalTest#dropsMoveInsideForEveryFacing`：四個朝向；角落、側牆、門框、屋頂、範圍外 1 格；物品與鸚鵡兩種大小。
  - `#deathMessageInBothLocales`：zh_tw 逐字，兩份都有 `%1$s`。

**舊行為下（RED）**：
- unconfirmed 案與寫入失敗案會逾時：Q 一直擋住，前者等不到準備完成，後者等不到封存。
- 600 ticks 案與寫入器案：照上面改寫之後，舊行為下本來就會過。它們守的是「重做不致死、照樣等人、旁觀者不擋」，由 mutation 證明有用。

**步驟**

- [x] S0：（Step 0 是 `81f887b`：T12 審查的 6 項 Minor，只改註解、Javadoc 與驗證 README，清單在 M8 SDD `t12a/step0-from-t12.md`。grep、行號與 `ExploreTrip` 的次序以 `379d976` 重核，結果在 SDD `t12a/impl/prep.md` 第 3 節：`holdEntityStorage` 多一處（T12 的 `M7ExploreSourceGameTests`，SOURCE 不經 `DestinationPreparer.project`，不受影響），其餘沒有增加；行號都仍正確；新 batch 在最後一個雜湊桶，首案不變，兩個首案都同步生成 B，不必補回 `generateStation`。）
  - 讀 spec 修訂節與 SDD `t12a/design.md`；處理 T12 的 Minor。
  - 以 T12 的實際 pin 重跑一次 grep，確認 SDD `t12a/design.md` 9.2 的清單沒有增加：
    - `ProjectionWriter.write`、`BLOCKED_BY_PLAYER`、`holdEntityStorage`、`GameMode.SPECTATOR`；
    - 等待原因的字串 `PREPARE 持續等待超過|checkpoint 未就緒|正在等：`。
  - 重核本 task 引用的 testmod 行號。
  - 以 SDD `t11/order.py` 的規則重算 `ExploreTrip` 的次序，確認首案會先生成當站區塊；T11 若拿掉了 `generateStation`，首案要補回。
- [x] S1：寫 JUnit、V23 與四個 M5 案。（RED commit `62ff25e`，帶 `ProjectionArrival` 的腳手架。JUnit `gate-m8-t12a-s1-red-j-M7ExploreArrivalTest-dd0032d4…` 2／2 以斷言失敗；V23 `gate-m8-t12a-s1-red-gt-1dac508b…` 以 `ARRIVED_BEFORE_ENTITIES` 失敗；M5 `gate-m8-t12a-s1-red-m5-7329ecd4…`：寫入失敗案逾時、600 ticks 案與寫入器案通過，unconfirmed 案在收斂當下以 `aliveWhileWaiting=false` 失敗，不是上面「舊行為下」預測的逾時：這個 witness 一併核保留確實擋在寫入之前，舊行為在寫入器裡就被玩家擋住、保留沒有生效。仍是舊行為造成的失敗，斷言沒有改。）
  - RED commit 帶 `ProjectionArrival` 的腳手架：`inside` 原樣回傳，`arrive` 與 `savePlayers` 都沒有人呼叫。
  - 記 RED root，應該失敗的是：JUnit 兩案、V23（`ARRIVED_BEFORE_ENTITIES`，因為舊行為先寫方塊）、unconfirmed 案、寫入失敗案。
- [x] S2：`ProjectionWriter` 與 `DestinationPreparer` 的等待。V23 改成走到 `NOT_KILLED` 才失敗。（`gate-m8-t12a-s2-gt-7a9c9712…` 以 `NOT_KILLED` 失敗；M5 `gate-m8-t12a-s2-m5-728bc802…`。）
- [x] S3：`arrive` 的取樣、移除、致死、死後收畫面、移進 interior；lang。（JUnit 2／2 通過 `gate-m8-t12a-s3-j-M7ExploreArrivalTest-26d8f9ce…`；V23 `gate-m8-t12a-s3-gt-21bf4481…` 以 `NO_PARTICLES` 失敗；M5 `gate-m8-t12a-s3-m5-a72849d0…`。）
- [x] S4：粒子、INFO、`savePlayers`。V23、V24 GREEN。（V23 `gate-m8-t12a-s4-gt-29f22059…` 通過；M5 四案 `gate-m8-t12a-s4-m5-7c69671c…` 通過；feat `1e93b72`。）
- [x] S5：mutation、focused、凍結 pin、完整回歸。（mutation 30 項全部以指定原因殺掉：第一輪 24 項中，23 項在 `1e93b72` 殺掉（SDD `t12a/impl/muts.out`）；m04 在補測試的 `bb4634a` 上重跑殺掉（`t12a/impl/muts-m04-rerun.out`，`gate-m8-t12a-mut-m04-m5-3-8f199d54…`、`…-m5-4-b77c19c9…`）。fix1 改寫的 m02、m03、m14、m15 與新增的 m25～m30 共 10 項在 `b10f596` 殺掉（`t12a/impl/muts-f1.out`），其餘 20 項沿用第一輪的結果。見下方「結案」。focused：`bb4634a` 一次（含 collapse probe 的 w4、w4b、w6、w6x）：`m8-t12a-f-bb4634a7/`、`gate-m8-t12a-f-m5-166dcc6c…`、`collapse-run-27f00f318c2d4cd7861edb456458a4ca`；`b10f596` 一次，同樣的 JUnit、三段與 M5 GameTest，依 fix1 的指示沒有重跑 collapse probe：`m8-t12a-f2-b10f596e/`、`gate-m8-t12a-f2-m5-3f1d3fa8…`。凍結 pin `b10f596`；完整回歸 `run-all-b062fbe2…` PASS；同 SHA CI run 48192038626 attempt 1 全 success。）

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| 只在 ledger 是新寫的（`WRITTEN`）時致死 | unconfirmed 案 `killedAtFirstArrival` |
| `DestinationPreparer` 拿掉「寫入之前不在」的判斷（重做也致死） | 600 ticks 案 `neverKilledOnRedo`；寫入失敗案的 Q2 也殺得到 |
| `ProjectionWriter` 拿掉 Controller 的判斷（重做也不等人） | 寫入器案 `firstWriteBlockedByQ` |
| `blockingPlayers` 不排除旁觀者 | 寫入器案 `firstWriteBlockedByQ`（多列了 S）、`firstWriteAfterQLeft` |
| 不等 entity storage | V23 `ARRIVED_BEFORE_ENTITIES` |
| 取樣排除旁觀者 | V23 `NOT_KILLED`（丙） |
| 玩家取樣框外擴（例如 `expand(0.01)`） | V23 `OUTSIDER_HIT`（戊） |
| 拿掉 1.0E-5 的內縮 | V23 `OUTSIDER_HIT`（戊）。玩家半寬是 float 的 0.3f，換成 double 是 0.30000001192，戊的 bbox 會越過外側面約 1.2E-8 |
| 傷害改成 `generic`（沒有 BYPASSES_INVULNERABILITY） | V23 `NOT_KILLED`（甲、乙、丙） |
| 拿掉 `onTeleportationDone` | V23 `NOT_KILLED`（甲） |
| 先致死、再移除實體 | V23 `DROPS_LOST` |
| 不清空載具內容 | V23 `ENTITY_LEFT`（礦車中心在範圍外，鐵錠會噴在範圍外那一格，移除迴圈碰不到） |
| 只移除一輪 | V23 `ENTITY_LEFT`（史萊姆） |
| 不收畫面 | V23 `DROPS_LOST`（地獄之星、終界珍珠；甲在測試中不會被移除，物品一直留在游標上） |
| 收畫面移到 `damage` 之前 | V23 `DROPS_LOST`：丙還活著，珍珠收回背包；旁觀者死亡不掉落背包，所以珍珠不在 interior。若再提前到記下實體之前，甲背包全滿，地獄之星會當場掉在側牆裡，T+1 也殺得到 |
| 不移進 interior | V23 `DROPS_LOST`（T+1，甲的物品還在側牆那一格） |
| 移進 interior 但不歸零速度 | V23 `DROPS_LOST`（T+1 物品的水平速度不是 0。死亡掉落有隨機的水平初速，游標物品朝視線方向拋出；除非每一件在兩個水平軸都剛好撞牆，否則一定看得到，機率可以忽略） |
| 只移 `ItemEntity` | V23 `DROPS_LOST`（鸚鵡、經驗球） |
| 不呼叫 `effects` | V23 `NO_PARTICLES` |
| checkpoint 之後不存死者 | V23 `DEATH_NOT_SAVED`（T+1 不是死亡狀態） |
| 存死者移到 checkpoint 之前 | V23 `DEATH_NOT_SAVED`（探針在 checkpoint 開頭就讀到死亡狀態） |
| `arrive` 移到判斷寫入結果之後 | 寫入失敗案 `killedBeforeSealing` |
| 死者名單放回 `SegmentProgress` | 寫入失敗案 `deathSavedAfterRetry` |
| `inside` 少夾一個軸 | `#dropsMoveInsideForEveryFacing` |

**已知沒有殺手的改動**（只靠程式審查）：

| 改動 | 理由 |
| --- | --- |
| 玩家取樣的比較改成含等號（保留內縮） | 戊的 bbox 只越過外側面約 1.2E-8，還在 1.0E-5 的內縮之內，結果相同；若要分辨，得另外擺一名剛好越過內縮的玩家，而那個位置本來就該死，沒有意義 |
| entity storage 的等待改看 `volumeChunks` | 只有在部分擺位殺得到：預載範圍要有 volume 以外的 chunk，大約 68% 的擺位如此。本案不做條件式斷言 |
| 拿掉寫入之後「Controller 已在」的再查 | 既有的 `ProjectionWriterCrashWindowMixin` 加上 `CRASH_POINT`，可以在寫完 Controller 那一格時把它清回 AIR，造出「寫入之後 Controller 不在」，不必新增 mixin。但成本高於這條的風險：<br>- 這樣一定得到 VERIFY_FAILED 而封存，要另外多一輪封存與重試。<br>- 若併進寫入失敗案：退避從 200 變成 400 tick，案約多 400 tick；`retriedOnce`、RESOLVE 的 INFO 次數等既有斷言都得改。<br>- `CRASH_POINT` 依 `M5TestHooks` 的說明，只給跨 JVM probe 用。<br>要做的話請 controller 決定（另開一案或改寫失敗案） |
| 沒有人死時不發粒子 | 要另造一次「沒有人死、旁邊又有觀察者」的第一次出現；現有各案都沒有，新加一案的成本高於這一條的風險 |
| `savePlayers` 的例外往外丟，或沒有先清空名單 | 要讓 `savePlayerData` 丟出例外。現有的 `PlayerNativeSaveWindowFaultMixin` 只會取消，而且綁在 M2 的 probe；`sideEffect` 本身有 `CollapseServiceTest.sideEffectWarningKeysAreClearedOnSuccess` |

先世界、後玩家這個次序，不另加原生 crash 窗口：窗口只在一次全伺服器存檔之內，加原生列要改 M5 collapse 的數字與驗收。V23 的 `DEATH_NOT_SAVED` 已經在同一個 JVM 內確定性地殺掉「先存玩家」的 mutant。

**focused**
- 新 JUnit、`CollapseServiceTest`、`CollapseLogMarkerGuardTest`、`ChamberStatusSignalTest`（兩份 lang 的 key 集合相同）；
- M7 段 `ExploreTrip`、`ExploreDoor`、`EntryTrip`（T11 的寫入失敗重試）；
- `gates.ps1 -Mode M5GameTest`；
- `m5-collapse-probe.ps1 -Only w4,w4b,w6,w6x`（重做、第一次、修復的跨 JVM 版）。

**段與時間**
- 新案放既有的 `ExploreTrip`，不加段。
- 新案本機估 14 秒：含 C 的同步生成，守的時間由 5 tick 加到 25 tick。照 T11 的換算（CI 約為本機的 3 倍），新案在 CI 約多 42 秒。
- 基準是 T11 `71e6075` 的 CI 實測：`ExploreTrip` 272 秒，9 案；T12 不加這一段的案。加上新案約 314 秒。
- 那次 CI 偏慢：`ExploreSelect` 377 秒，約是它歷來中位數 295 秒的 1.28 倍（SDD `t11/prep.md` 第 7 節）。換算成一般速度約 255 秒，慢的時候（×1.37）約 350 秒。
- 即使把 272 當成一般值，再乘 1.37 也約 430 秒，仍低於 450 秒的回報線；但餘裕只剩約 20 秒，T12A 的 CI 出來之後要核。
- `Main` 只多 2 個 JUnit，不到 1 秒（最高 401 秒）。
- M5 GameTest 案數不變；寫入失敗案多約 10 tick，外加一次範圍的同步生成。
- 照 T11 草稿推算，新 batch 排在 `ExploreTrip` 最後一個雜湊桶，首案不變（`root_off_general_trip_completes` 或 `after_dead_trip_no_departure`）；S0 再以實際 pin 重算。

**預期值**（接 T12 草稿；前面各片定稿之後，以實際數字為準）
- `portable.junit` 179 → 181；`windows.gametest` 176 → 177；Windows 合計 229 → 230；Ubuntu 54 不變。
- `m7game` 只有 `ExploreTrip:9` 變成 `ExploreTrip:10`；完整回歸 JUnit 1334 → 1336。
- 不變：M5 GameTest 60、M5 collapse 69、M7 原生 65 列／130 phase、單份負控 632、recovery 25、m7scale 15、M6 35。

**門檻**　production。

**commit**　`test(m8): 投影艙第一次出現 RED`（本機）→ `feat(m8): 投影艙第一次出現的粒子與佔位致死`。

**結案（2026-12-09）**
- commit：Step 0 `81f887b`（`docs(m8)`，T12 審查的 Minor）→ RED `62ff25e` → feat `1e93b72` → 只改測試的 `bb4634a`（mutation m04 的錯因修正，見下）→ 審查修正的 RED `1eb75a9` → `fix(m8): T12A 審查` `b10f596`（code pin）。
- 與本節字面不同的地方（controller 的決定或核可，不是使用者裁示）：
  - 死後收畫面的第一步：上面「`ProjectionArrival` 的內容」第 4 步寫 `closeHandledScreen()`，實作改用 `onHandledScreenClosed()`（PRODUCTION-01，見下）。
  - 預期值：上面寫 `portable.junit` 179 → 181、完整回歸 JUnit 1334 → 1336（接 T12 草稿）；T12 的 Step 0 多 1 案，實際是 180 → 182、1335 → 1337。`windows.gametest` 176 → 177 與 `ExploreTrip:10` 和上面相同。
  - mutation 由 24 項增為 30 項，已知沒有殺手由 5 項增為 7 項（fix1，見下）；m15、m21、m23 以等價的單處取代表示（收畫面與存死者都以「在前面插入一次」表示移動，死者名單以「新的一段開始時清空」表示放回 `SegmentProgress`；controller 同意）。
  - focused 的 JUnit 另加 `M7HomeFeedbackTest`、`ChamberCollapseDependencyGuardTest`（共 6 類）；`b10f596` 那次依 fix1 的指示沒有重跑 collapse probe。
  - 測試另加的前提自核與 witness：fixture 自核（`M8_T12A_FIXTURE`、`M8_T12A_PRECONDITION`、`M5_T12A_FIXTURE`）、unconfirmed 案核保留確實擋在寫入之前、600 ticks 案與寫入失敗案的 witness 提早記；丁撿東西的站位夾進 interior；寫入器案第 1 步不成立時先以 witness 回報（`bb4634a`，斷言不變）。
- 審查：正式三席 規格 Approved with minor（Minor 4）、品質 production Changes required（Important 1、Minor 4）、品質測試 Approved with minor（Minor 7）。Important 是 `PRODUCTION-01`：死後的 `closeHandledScreen()` 送出 CloseScreen 封包，排在死亡封包之後，client 會把帶死亡訊息的死亡畫面換成沒有訊息的那一個；反駁驗證後成立。fix1 在同一輪處理全部：
  - `PRODUCTION-01`：改用不送封包的 `onHandledScreenClosed()`，第二步 `playerScreenHandler.onClosed` 保留；V23 的 `NOT_KILLED` 另核死者沒有收到 CloseScreen，在舊程式上取得 RED（`gate-m8-t12a-f1t-red-gt-8f12bc15…`，三名死者都是 `+CloseScreen×1`），套上修正之後通過（`gate-m8-t12a-f1-gt-44a5d2f9…`；M5 四個 batch `gate-m8-t12a-f1-m5-54c45624…`）。偏離本節字面由 controller 核可。
  - 其餘：第一次出現的判定收成共用的 `ProjectionWriter.arriving`（`PRODUCTION-04`）；移除數只計確實已移除的、同一個實體的例外只記一則（`PRODUCTION-03`）；死者存檔失敗的 WARN 去重鍵帶玩家（`PRODUCTION-05`）；`FIRST_WRITE` 的說明（`SPEC-01`）；600 ticks 案到 WARN 為止保留 entity storage（`SPEC-02`）；`NO_RECORD` 另核目的地、選門者與移除數，另加「只有死者也記」「沒有人死也沒有移除就不記」兩個 witness（`SPEC-03`、`TESTS-02`）；清空範圍外包一層石頭，擺設之前核沒有流體（`TESTS-01`）；合成格與另開的容器畫面（`TESTS-03`）；checkpoint 恰一次（`TESTS-04`）；粒子數量大於 0（`TESTS-05`）；拆出 `heldBeforeFirstWrite`（`TESTS-06`）；寫入失敗案退避之後回到準備的等待上限 400 → 150，tickLimit 1200 不變，實測用量最多 2／150（`TESTS-07`）。`SPEC-04`、`PRODUCTION-02` 不改程式，列 M8 note 的已知限制表。
  - fix1 窄審三席（closure、production、測試）都是 Approved with minor，沒有 Critical 與 Important；Minor 5＋2＋2（`F1-TESTS-02`＝closure `F2`）。都不在 T12A 改程式，因為改 production（即使只有 Javadoc）會讓 `b10f596` 的完整回歸作廢。去處：只改 testmod 的三項（`F1-TESTS-01`、`F1-TESTS-02`＝closure `F2`、closure `F5` 的 M5 部分）移到 T13 的 Step 0（M8 SDD `t13/step0-from-t12a.md`），T13 照 plan 的門檻（一席審查＋定向＋同 SHA CI），不碰 `src/main`；只改 production Javadoc 的三項（closure `F1`、`PRODUCTION-F1-01` 的 Javadoc、`PRODUCTION-F1-02`＝closure `F5` 的 `ProjectionWriter` 部分）延到 T15，在最終 code pin 之前做，由 T15 的完整回歸與整分支兩席審查涵蓋（M8 SDD `t15/from-t12a.md`）；只在 SDD 的 closure `F3`、`F4` 與 `t12a/design.md` 的順序句（closure `F1` 的 SDD 部分）已在 T12A 內改好；`PRODUCTION-F1-01` 的行為面（寫入失敗、Controller 沒有寫成時，已寫的格可能在人身上）不改程式，列 M8 note 的已知限制表。這些是 controller 的決定。
- mutation：30 項全部以指定原因殺掉：第一輪 24 項中，23 項在 `1e93b72` 殺掉（SDD `t12a/impl/muts.out`）；m04 在補測試的 `bb4634a` 上重跑殺掉（`t12a/impl/muts-m04-rerun.out`，`gate-m8-t12a-mut-m04-m5-3-8f199d54…`、`…-m5-4-b77c19c9…`）。fix1 改寫的 m02、m03、m14、m15 與新增的 m25～m30 共 10 項在 `b10f596` 殺掉（`t12a/impl/muts-f1.out`），其餘 20 項沿用第一輪的結果。m04 第一次失敗在寫入器案的第 2 步，不是指定的 witness；`bb4634a` 讓第 1 步不成立時先回報，斷言不變，原 root 保留。已知沒有殺手 7 項：上表 5 項（最後一項另含「去重鍵不帶玩家」），加「INFO 的條件只看死者」與「移除數、例外 WARN 的計法」；清單在 M8 SDD `t12a/impl/mutate_list.py`。
- focused：`bb4634a` 一次（含 collapse probe 的 w4、w4b、w6、w6x）；`b10f596` 一次，同樣的 JUnit、三段與 M5 GameTest，沒有重跑 collapse probe。都 PASS（root 見 S5）。完整回歸與同 SHA CI 見 M8 note 的 T12A 結案節。

### Task 13：跨 JVM `explore` 族與舊資料（V16 狀態窗口、V17）

**規模** L｜**T4 檔** **是**（`M7HomeClosurePhases.rows()` 加一行，依 Q1）｜**審查** 一席（只改 testmod 與腳本；若必須改 production，改走完整門檻與兩席）｜**依賴** T12A

**新增**　`G/M7ExplorePhases.java`（12 列的 phase 表、fixture、halt 與 final receipt、斷言），必要時 `M/M7ExploreWindowMixin.java`（`HomePassage` 一般門支的 cut 點，只通知、不改參數與結果，`require=1`、`allow=1`）。

**修改**
- `G/M7HomeClosurePhases.java`（`rows()` :133-141 加 `rows.addAll(M7ExplorePhases.NAMES)`）、`G/M7HomeProbe.java`（依列名分派）。
- `S/m7-home-probe.ps1`：用法說明 :11-18；`-Family` 的 ValidateSet :24 加 `explore`；manifest（:157 前後）；分片的列數與族名清單 :161（`13,13,13,4,4,10,7,1` 與 `restart,receipt,corridor,transfer,entry`）；`$aggregateCombinations` :664-667 的族組合；:640 的 summary 族名核對；`Assert-M7ExploreCrash`／`Assert-M7ExploreReopen`；族負控 P_x（上限 20）。
- `S/m7-inventory.json`：`windows.native` 77 列（V17 (c) 改原生列時 78 列）；`portable.junit` 加 `M7HomeAttachActionTest#generalSelectedRowAttachesTicketAndSpace`；`windows.gametest` 加 V17 的 GameTest。
- `S/run-all.ps1`（:55-65、:304-313 的 65／130 → 77／154；V17 (c) 改原生列時 78／156）、`.github/workflows/build.yml`（依 Q3：`corridor` 片的 values 改 `corridor,explore`；aggregate 改 `summaries=9 rows=77 phases=154`，條件式見門檻）、`J/corridor/M7HomeAttachActionTest.java`、`G/M7ExploreDepartureGameTests.java`（V17 一案）、`S/README.md`。
- 只讀使用 `M7NativeSaveFault`、`M7HomeCorridorWindowMixin`、`SessionJournalWindowFaultMixin`。

**列（族 `explore`，[P-2]）**　`explore-select-moved`（一般門選擇 possiblyMoved：crash 前 pending 期間他人點門 REJECTED；reopen strict 載入 SELECTED 並續行）、`explore-select-moved-saved`（同上，crash 前先原生存檔：`JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED`、之後 checked 提交都失敗）、`explore-home-select-pending`、`explore-selected-returning`、`explore-selected-dormant`、`explore-source-after-door`（reopen 時原參與者不在艙內、當站斷電仍完成移除）、`explore-after-materialize`、`explore-before-complete`、`explore-ready-restart`（RESTART_CLOSED）、`explore-ready-unreadable`（曾 READY 的 AU 恢復後 RESTART_CLOSED）、`explore-dead-root-selected`、`explore-unreadable-invalid`（2026-12-09 使用者裁示加，見下方補充）、`explore-old-unselected`（V17 (c) 的 GameTest 做不出來之後，依下方補充第三點加的原生列；見下方「結案」）。

**具名驗證**　V16 每列的 crash、reopen 兩 phase 具名斷言（runner 與 Java 斷言名稱清單）；V17：`M7ExploreDepartureGameTests.m7_rows_finish_with_original_meaning_under_m8`（M7 未選定 → 回 B；已選 HOME → M7 續行；CLOSE 待收尾 → M7 收尾；舊候選列）；`M7HomeAttachActionTest#generalSelectedRowAttachesTicketAndSpace`。V17 的「M7 B 重試記號依 M7 規則清除」已由 T6 的 `legacy_entry_retry_flag_clears_by_m7_rules` 承接，這裡不另加。

**補充（2026-12-09，使用者裁示；原話與讀法見 M8 note 的 T12A 結案節）**
- 加第 12 列 `explore-unreadable-invalid`（D-33 的真重啟：重啟限定的封存之後，開服時當站紀錄錯配 → 重試回到準備、改封永久，管理員 ERROR 恰一則，原艙可解除；設計在 M8 SDD `t13/design.md` 3.1）。列數 77、phase 154；aggregate `summaries=9 rows=77 phases=154`；分片計數字串的最後一段是 12（V17 (c) 改原生列時分別是 78、156、`rows=78 phases=156`、13，見第三點）。只加這一列，T11 建議的另一列（SEALED 已寫、門還沒關就崩潰）不加。
- 負控數依實測，備稿估：單份完整 744、CI 門態彙總 834、`-Family explore` 分片 127，族負控 P_x 16（M8 SDD `t13/prep.md` 第 2 節）。
- V17 (c)（M7 未選定 → 回 B）：先以 30 分鐘為限試做 GameTest；做不出來就照 D5(ii) 加一列原生「RecordVersion 2 未選定列重啟回 B」，常數再 +1（78 列、156 phase；T14 之後 86／172；T15 `-Rows 86 -Phases 172`）。V17 (d)（舊候選列）：做不出來就交給 V20 的 M4～M6 既有案。兩者的結果都寫進 T13 的結案。

**步驟**
- [x] S0：確認 Q1、Q3 的裁示；讀 `S/README.md` 的 M7 home probe 各族節；Step 0 Minor。（Q1、Q3 是使用者 2026-12-07 的裁示（M8 note「plan 採用與使用者裁示（2026-12-07）」節）。Step 0 是 `41446d7`：T12A 窄審只改 testmod 的三項，清單在 M8 SDD `t13/step0-from-t12a.md`；編譯 `gate-m8-t13s0-compile-6ee0413e…`、M5 兩個 batch `gate-m8-t12a-t13s0-m5-e2eb6a1b…` 2／2、V23 `gate-m8-t12a-t13s0-v23-82805f73…` 1／1，mutation m27、m28、m29 都以原 marker 殺掉（SDD `t13/step0-muts.out`）。）
- [x] S1：寫第一列 `explore-select-moved` 的 phase 與 runner，`m7-home-probe.ps1 -Only explore-select-moved` 至 PASS。（`m7-home-run-db9d430d709c` PASS。第一次 `m7-home-run-b9c0c3bd39b8` 在 reopen 以 `UUID string too large` 失敗：crash 的 setup 寫了 `UniverseId.toString()`，改寫 `universe.value()`，原 root `m7-home-b9c0c3bd39b8-explore-select-moved` 與原判保留。單列 `-Only` 都在 `db92155` 加未提交的改動（`treeClean=false`）上跑，只當開發證據；乾淨 pin 的證據是 S12、S14。）
- [x] S2～S11：其餘 10 列，每列一步（寫 phase → `-Only <列>` → PASS）。2026-12-09 加的 `explore-unreadable-invalid` 接在最後，做法相同（不另編號）。（PASS 的 summary（`m7-home-run-…`，列名省略 `explore-` 前綴）：`home-select-pending` 是 `cd06160aa7be`；`source-after-door` 是 `1fbf76b12ad1`（主案，第一次就 PASS）；`select-moved-saved`、`selected-returning`、`selected-dormant`、`after-materialize`、`before-complete`、`ready-restart`、`ready-unreadable` 七列在同一次 `-Only` 的 `ab0f6c3b4b79`；`dead-root-selected`、`unreadable-invalid` 在 `19b354637e1a`。V17 (c) 改的第 13 列 `old-unselected` 照同樣的做法：`4ae3440a983b`。修正後重跑、原 root 與原判保留的 FAIL：`m7-home-db85af8ae681-explore-home-select-pending`（crash：點門之後、HOME 選擇邊寫出之前，候選照常追加，和點門時記下的列逐字比對不成立，改核「未選定的 SUPERPOSITION、RecordVersion 3、flushed＝current、沒有隔離」；這次的斷言訊息印了整列，log 長到 32 MB）、`m7-home-0167ad52bd28-explore-m7-unselected`（改名前，`M7_HOME_CONFIG_NONCE`）。都是開發證據，同 S1。）
- [x] S12：族負控、`-Family explore` 與 `-VerifySummary … -SelfTest`。（第一輪 `cbf8ab7`：`m7-home-run-b75e5ae2cd8d` 13 列 PASS（472.1 秒），`-VerifySummary … -SelfTest` 以 `M7_HOME_SELFTEST_MISSED：explore-select-moved-0` 失敗，原判保留（SDD `t13/impl/logs/s12-family-r1-verify.log`）：列專屬負控的變數 `$case` 在 `Test-M7Rejected` 的 scriptblock 裡被參數 `$Case` 遮住，沒有套上；`1e18bc3` 只改 runner 修正，以它重驗同一份 summary（`-ExpectedHead cbf8ab7`）：`M7_HOME_VERIFIED_SHARD PASS rows=13／78 phases=26 negativeChecks=136`。第二輪 `1e18bc3`：`m7-home-run-a10f3905af09` 13 列 PASS（454.5 秒），`M7_HOME_VERIFIED_SHARD PASS rows=13／78 phases=26 negativeChecks=136 selfTestSeconds=1.1 selection=family:explore HEAD=1e18bc3…`。）
- [x] S13：run-all 與 build.yml 的列數、aggregate；V17 一案與 attach JUnit。（在 `cbf8ab7`：`Entry` 段 `M7_VERIFIED PASS platform=Windows segment=Entry junit=0 gametest=23`（`m8-t13-entry-cbf8ab75`）、`Main` 段 `junit=183 gametest=36`（`m8-t13-main-cbf8ab75`），兩段的 `-VerifyOnly -SelfTest` 都 PASS；`M7HomeAttachActionTest` 6／6（`gate-m8-t13-s13-M7HomeAttachActionTest-4d72c06c…`）。`1e18bc3` 只改 runner 的 SelfTest，不經過這兩段與 JUnit，沒有重跑（審查確認這個推論）。run-all、build.yml、inventory 的常數由審查第 2 節逐項核對；aggregate 的實跑見 S15 的同 SHA CI。V17 的 GameTest 只承接 (a)(b)，(c)(d) 見下方「結案」。）
- [x] S14：定向驗證（含全部 77 列一次；條件式見門檻）。（V17 (c) 改原生列，條件式成立，是 78 列：`1e18bc3`、工作樹乾淨，`m7-home-run-80e7dbd61f21`（2886.9 秒，約 48 分，沒有跨午夜）；`-VerifySummary … -ExpectedHead 1e18bc3 -RequireComplete -SelfTest`：`M7_HOME_VERIFIED_COMPLETE PASS rows=78 phases=156 negativeChecks=753 selfTestSeconds=9.8 selection=all HEAD=1e18bc3…`（SDD `t13/impl/logs/s14-full-r1-verify.log`）。）
- [x] S15：run-all 常數的核對（技術席 M-8）：對 S14 產生的 77 列（條件式見門檻）完整 summary 跑 `m7-home-probe.ps1 -VerifySummary <summary> -ExpectedHead <SHA> -RequireComplete`，把輸出行套用 `run-all.ps1` :62、:313 的 regex（以 pwsh 一行比對），兩者都恰一行相符；之後 push、讀回 CI。（在同一個 pwsh 收輸出字串之後套 regex：`S15 ExpectedHead hits=1`、`S15 startHead hits=1`（SDD `t13/impl/logs/s15-r2.log`）。第一次以 log 檔套 regex 得 hits=0，是 console code page 把全形「（」寫壞，不是 runner 的問題，原判保留（`s14-full-r1-s15.log`）。push 是 2026-12-09 15:5x（`db92155..1e18bc3`）；同 SHA CI run 48256328000 attempt 1 全 success（aggregate `summaries=9 rows=78 phases=156 negativeChecks=843`）。）
- [x] S16：定向驗證另做一項 mutation（不提交）：CPM :868 改回 `Home.selection` 判斷 → `M7HomeAttachActionTest#generalSelectedRowAttachesTicketAndSpace` 失敗（T3 已由 `selectedCoversGeneralSelection` 觀察，這裡以具名案再驗一次）。（KILLED：CPM 的 `if (!row.selected())` 改成 `if (!row.homeSelected())`（`1e18bc3` 的 :936；上面的 :868 是 `efef17c` 的行號），`generalSelectedRowAttachesTicketAndSpace` 以 `ATTACH_GENERAL_SELECTED_DROPPED` 失敗、其餘 5 案通過（`gate-m8-t13-s16-mut-M7HomeAttachActionTest-0a6d4429…`）；還原後 SHA-256 與 mutation 前相同（實作報告；審查沒有另外核對）。）

**定向驗證**　`m7-home-probe.ps1 -Family explore`（兩輪）與 SelfTest；全部 77 列 `m7-home-probe.ps1` 一次並 `-VerifySummary … -RequireComplete -SelfTest`（輸出 `rows=77 phases=154`；V17 (c) 改原生列時 78 列、`rows=78 phases=156`）；M7 段 `Main`（JUnit 集合）、`Entry`（V17）；`M7HomeAttachActionTest`。

**門檻**　只改測試與腳本：一席審查＋定向＋同 SHA CI（aggregate `summaries=9 rows=77 phases=154`；V17 (c) 改原生列時 `summaries=9 rows=78 phases=156`，見上方補充）。

**commit**　`test(m8): 跨 JVM explore 族與舊資料`。

**結案（2026-12-09）**
- commit：Step 0 `41446d7`（T12A 窄審只改 testmod 的三項）→ `cbf8ab7`（本體，10 檔）→ `1e18bc3`（`test(m8): explore 族負控的變數遮蔽`，只改 `m7-home-probe.ps1`；code pin）。`src/main` 沒有改；T4 檔只有 `M7HomeClosurePhases.rows()` 加一行（依 Q1）；沒有加 mixin（上面「必要時」的 `M7ExploreWindowMixin` 不需要）。
- 列：13 列（`windows.native` 78 列、156 phase）。第 12 列 `explore-unreadable-invalid` 依使用者 2026-12-09 09:16 的裁示加。第 13 列 `explore-old-unselected` 是 V17 (c) 的原生替代：GameTest 兩種做法都不成立——正式出發之後以 checked restore 拿掉 Explore，journal 以 `REJECTED` 拒絕（`HomeSessionRecord.edge` 只允許 HOME 選擇邊拿掉 Explore；`gate-m8-t13-v17-r1-618b47cf…`）；以正式 journal 入口直接造的 M7 列沒有 runtime，當站斷電不轉 RETURNING（`LOW_NOT_RETURNING`；`gate-m8-t13-v17-r2-c5c94369…`）——依同一裁示的條件（controller 的讀法：做不出來就照 D5(ii) 加一列原生）改成原生列。原名 `explore-m7-unselected` 含數字，被 T4 檔的 nonce 樣式（列名部分是 `[a-z]+(-[a-z]+)+`）以 `M7_HOME_CONFIG_NONCE` 拒絕而改名（原 root `m7-home-0167ad52bd28-explore-m7-unselected` 保留）。條件式成立：本 task 78／156、aggregate `summaries=9 rows=78 phases=156`；Task 14 之後 86／172；Task 15 `-Rows 86 -Phases 172`。
- V17 (d)：**沒有試做** 30 分鐘的 GameTest，直接交 V20 的既有案：M5 GameTest `M5CollapseGameTests#dormant_source_receipt_resumes_only_on_a_powered_enabled_entry_edge`、`#native_source_selection_collapses_returns_the_cohort_and_opens_the_door_windows`、`#nether_side_doors_are_refused_and_an_m4_source_receipt_still_completes_windows`（同 SHA CI 的 M5 GameTest 必跑），以及 M5 跨 JVM 鏈 `w10`、`w11`（只在完整回歸：上一次是 `b10f596` 的 `run-all-b062fbe2…`，M8 build，PASS；下一次是 T15）。M8 的 `HomePassage`、`HomeClosure` 不碰舊候選列由型別保證，沒有明確斷言。使用者 2026-12-09 09:16 回覆「其他兩件照你的建議」，controller 讀成的建議是「做不出來就交給 V20」；這裡不是做不出來，是沒有試做。controller 接受這個偏離（T13 審查 M-1），已告知使用者（2026-12-09 16:0x，controller 在對話中告知）；細節見 M8 note 的 T13 結案節。
- 與本節字面不同的其他地方（controller 的決定，不是使用者裁示）：
  - V17 的 GameTest `m7_rows_finish_with_original_meaning_under_m8` 只承接 (a) 已選 HOME → M7 續行、(b) CLOSE 待收尾 → M7 收尾（上面「具名驗證」寫一案涵蓋四種）；(c) 是第 13 列，(d) 見上一點。
  - `explore-source-after-door`（第 6 列）採主案：cut 在 checkpoint 之後、移除之前，比列名的「改門之後」再晚一步（磁碟上門已是一般開門、checkpoint 已落盤、紀錄還在）。做法是在 checkpoint 的窗口武裝 `M7NativeSaveFault`（只讀使用），讓移除的 checked 寫出失敗之後 halt；第一次就 PASS，沒有用到備案（cut 在改門之後、checkpoint 之前）。「checkpoint 本身沒有撞到故障」缺見證，審查 M-5 交 T14 的 Step 0。
  - 單列 `-Only` 有幾列合併在同一次跑（見 S2～S11）；S16 的行號見 S16。
  - 負控數依實測：上方補充的備稿估 744／834／127 是 12 列時的；13 列是單份完整 753、`-Family explore` 分片 136（實測）、門態九份彙總 843（CI run 48256328000 實測）、family 七份 823（推算，未驗）；族負控 P_x 17（終局種類 4、列專屬 13）。
- 審查：一席（規格＋品質）Approved with minor，C0／I0／M8（M8 SDD `t13/review.md`）。不另開 T13 修正輪，因為都是 Minor、T13 pin 已有定向證據；這些是 controller 的決定，不是使用者裁示。M-1（V17 (d) 的結案措辭）與 M-2（驗證 README 三處沒跟上 explore 族）在 T13 結案文件處理，M-1 提到的 V17 GameTest Javadoc 的引用併在 T14 Step 0 的 M-3 一起改；M-3～M-7 移到 T14 的 Step 0（M8 SDD `t14/step0-from-t13.md`）；M-8（testmod 的大段重複）記入 M8 note 的技術債表。Step 0 `41446d7` 不在這一席的範圍，另有一席補審（M8 SDD `t13/step0-review.md`），Approved with minor，C0／I0／M4，S0-M-1～S0-M-3 交 T14 的 Step 0，S0-M-4 不處理。
- 依本節門檻沒有完整回歸，T15 以最終 code pin 跑。同 SHA CI 與額度見 M8 note 的 T13 結案節。

### Task 14：正式端到端與 `explore-trip` 族（V11、V16 的移動與結案窗口）

**規模** L｜**T4 檔** **是**（`M7HomeClosurePhases.rows()` 再加一行，依 Q1）｜**審查** 一席（同 T13）｜**依賴** T13

**新增**　`G/M7ExploreTripPhases.java`（8 列）、`docs/manual-acceptance/2026-12-06-m8-manual-smoke.md`（H01～H09 未執行的清單，第 8 節）。

**修改**
- `G/M7HomeEntryTripGameTests.java`（`formal_projection_trip_uses_real_controls` 延伸為正式 A→B→C→A）、`G/M7HomeClosurePhases.java`（`rows()` 加 `rows.addAll(M7ExploreTripPhases.NAMES)`）、`G/M7HomeProbe.java`。
- `S/m7-home-probe.ps1`：:11-18、:24（`explore-trip`）、manifest、:161、:640、:664-667；族負控 P_t（上限 20）。
- `S/m7-inventory.json`（85 列）、`S/run-all.ps1`（85／170）、`.github/workflows/build.yml`（依 Q3：`restart-receipt` 片的 values 改 `restart,receipt,entry,explore-trip`；aggregate `summaries=10 rows=85 phases=170`）。2026-12-09 使用者裁示 T13 加 1 列；V17 (c) 改原生列時各再 +1（86／172）。
- `S/README.md`：另寫兩段管理員說明：M7 build 不能開有 M8 列的存檔（spec 7.2）；只有 UNIVERSE 一般門列與 HOME 列留單 SID 收據，SOURCE 與未選定返還不留（spec 第 14 節）。

**列（族 `explore-trip`）**　`explore-move-before-crossed`、`explore-crossed-before-save`、`explore-move-and-save`（B→C 的三個移動存檔窗口）、`explore-close-before-close`、`explore-close-after-door`、`explore-close-after-publish`、`explore-close-after-remove`（一般門列的 CLOSE 縫隙；cut 點沿 `M7HomeCloseWindowMixin`、`M7HomeReceiptWindowMixin`，只讀使用）、`formal-continuous-trip`（V11 原生：正式 A 旅程到 B → B 親手關門出發 → 一般門越膜到 C → C 親手關門出發 → HOME 越膜回 A 同 XYZ）。

**具名驗證**　V11 GT：`formal_projection_trip_uses_real_controls` 斷言 `m5.arrived_*`、C 的 Context＝CATALOG(C)、EXISTING pool 可含 B、C 出發後點 HOME 的列是 RecordVersion 2、A 同 XYZ 與 `home_arrived`；V11 原生 `formal-continuous-trip` 的 crash／reopen 斷言；V16 七列的具名斷言。

**步驟**
- [x] S0：讀 spec V11、V16、§14；Step 0 Minor。（Step 0 是 `5c593c7`：T13 審查 M-3～M-7 與 Step 0 `41446d7` 補審的 S0-M-1～S0-M-3，清單在 M8 SDD `t14/step0-from-t13.md`；spec V11、V16、第 14 節的讀法在 SDD `t14/design.md`。驗證：M5 GameTest 兩個 batch（`m5_universe_prepare_unconfirmed`、`m5_universe_prepare_new`）2／2，含 S0-M-2 的 `controlEntitySpawned`、`controlEntityCleared`（`gate-m8-t14-s0-m5-d42ec8f2…`，在套用 Step 0、還沒提交的工作樹上跑）；mutation m27、m28 都以原 marker 殺掉、逐位元還原（SDD `t14/impl/logs/s0-mut.out`）；`5c593c7` 的 `-Family explore`＋`-VerifySummary … -SelfTest`：`M7_HOME_VERIFIED_SHARD PASS rows=13／78 phases=26 negativeChecks=136`（`m7-home-run-80837312b341`，458.0 秒）。V23 `clearSite` 的同一改動（S0-M-1）本機沒有定向，由 S13 的同 SHA CI 的 `ExploreTrip` 段涵蓋。）
- [x] S1：延伸 V11 GT，M7 段 `EntryTrip` 至 PASS。（`b7a8a64`：`M7_VERIFIED PASS platform=Windows segment=EntryTrip junit=0 gametest=14`，`-VerifyOnly -SelfTest` 同樣 PASS（root `m8-t14-entrytrip-b7a8a648`，整段 90 秒）；修正輪 1 的 `b681183` 同樣 PASS（`m8-t14-entrytrip-b6811830`，91 秒）。`b7a8a64` 的同 SHA CI 48288228279 在這一段以 `GENERAL_READY_NOT_REACHED` 失敗（一般門段等新宇宙 C 準備好的上限選錯），修正輪 2 的 `2bcaf71` 改上限之後同樣 PASS（`m8-t14-entrytrip-2bcaf710`，88 秒）。GT 前段依 spec V11（「不以 fixture 建列」）改成正式的 M5 A→B（草稿審查 I-3）：備稿原本沿用 fixture 造的 B，controller 判斷接受成偏離等於縮小驗收、要問使用者，所以照 spec 改寫（以 60 分鐘為限，實際在限內完成）。batch 定向四次，前兩次 FAIL、原 root 保留：`gate-m8-t14-v11a-c6feaf0b…`（`M5_PREMATURE`：對照段返還之後先供電就出發）、`gate-m8-t14-v11b-dd0dde00…`（`M7_T73_PRECONDITION`：M5 旅程的終局讓 A 門開、上 latch）；後兩次這一案 PASS（只跑這個 batch，段的精確集合核對因此以 `M7_GAME_SEGMENT_CLASS_MISSING` 不符，以 XML 判讀，不當段的 PASS）。）
- [x] S2～S9：八列，每列一步（`-Only <列>` → PASS）。（8 列各自第一次就 PASS，分三次 `-Only`：第 1 列 `m7-home-run-5f689c17d76b`、第 2～7 列 `m7-home-run-dc99baba3310`、第 8 列 `m7-home-run-664e651e113a`；都在 `3f51701` 加未提交的本體上（`treeClean=false`），只當開發證據，乾淨 pin 的證據是 S12。D3 實測：第 1 列 RESTART_CLOSED，第 2～7 列 ALL_CROSSED（第 8 列的 HOME 列也是 ALL_CROSSED），與讀碼（`HomeClosure.decide`）相同。）
- [x] S10：族負控、`-Family explore-trip`、run-all 與 build.yml。（族負控 P_t 9（終局只有 REMOVED 一種 1 個、每列 1 個列專屬）；`-Family explore-trip` 見 S12；run-all 兩處 86／172、build.yml `restart-receipt` 片的 `values: restart,receipt,entry,explore-trip` 與 aggregate `summaries=10 rows=86 phases=172`、inventory 86 列，由審查第 1 節逐項核對；aggregate 的實跑見 S13 的同 SHA CI。）
- [x] S11：README 管理員說明、人工清單草稿。（驗證 README 兩段管理員說明：「M7 build 不能開有 M8 列的存檔（M8 spec 7.2）」與「哪些旅程留下單 SID 收據（M8 spec 第 14 節、7.5）」；前一段在修正輪 1 依審查 M-3 把 RecordVersion 3 改寫成「M8 列」。人工清單 `docs/manual-acceptance/2026-12-06-m8-manual-smoke.md`：H01～H09 寫成「要驗什麼／怎麼做／應該看到」，狀態都是「未執行」，執行在 T15；使用者 2026-12-09 20:3x 已同意由 Claude 代操作。）
- [x] S12：定向驗證（含全部 85 列一次；條件式見門檻）。（`b7a8a64`、工作樹乾淨：`-Family explore-trip` 兩輪 `m7-home-run-f916b36a6c14`（290.2 秒）、`m7-home-run-58ea8f92be96`（289.8 秒），兩輪都是 `M7_HOME_VERIFIED_SHARD PASS rows=8／86 phases=16 negativeChecks=88`（SelfTest 0.7／0.6 秒）；全部 86 列 `m7-home-run-4910a7bdff2b`（3013.7 秒，約 50 分，沒有跨午夜）＋`-RequireComplete -SelfTest`：`M7_HOME_VERIFIED_COMPLETE PASS rows=86 phases=172 negativeChecks=826 selfTestSeconds=10.5 selection=all HEAD=b7a8a64…`（SDD `t14/impl/logs/full1-verify.log`）；`EntryTrip` 段見 S1。修正輪 1 的 `b681183`：`-Only formal-continuous-trip`（`m7-home-run-bc2ef1a8abf6`）PASS、`-Family explore-trip` 一輪（`m7-home-run-df901fa0bd9c`，290.9 秒）＋`-SelfTest` 是 `rows=8／86 phases=16 negativeChecks=88`、`EntryTrip` 段 PASS，依 controller 的指示沒有重跑 86 列。修正輪 2 的 `2bcaf71`：`EntryTrip` 段 PASS（`m8-t14-entrytrip-2bcaf710`）、V11 batch 定向兩次 PASS、`-Only formal-continuous-trip`（`m7-home-run-a8318fd21adf`）PASS；只改兩個等待上限，也沒有重跑 86 列。同 SHA CI 跑全部分片。）
- [x] S13：run-all 常數的核對，做法同 T13 S15，對 S12 產生的 85 列完整 summary（`rows=85 phases=170`；條件式見門檻）；之後 push、讀回 CI。（在同一個 pwsh 收 `-VerifySummary … -ExpectedHead b7a8a64 -RequireComplete` 的輸出，套 `run-all.ps1` :62、:313（`2bcaf71` 的行號；修正輪 1 只改註解，修正輪 2 沒有改 run-all）的 regex：`S15 ExpectedHead hits=1`、`S15 startHead hits=1`（SDD `t14/impl/logs/full1-s15.log`）。push 是 2026-12-09 19:0x（`eb0abe2..b7a8a64`）、19:34（`b7a8a64..b681183`）與 20:07（`766a7e8..2bcaf71`；中間的 `766a7e8` 是 T15 第一筆）。`b7a8a64` 的同 SHA CI 48288228279 是 failure（見 M8 note 的 T14 結案節）；`2bcaf71`（T14 的 code pin）的同 SHA CI run 48298436388 attempt 2 全 success（attempt 1 的 windows-native 依單一 job 重跑規則重跑；aggregate `summaries=10 rows=86 phases=172 negativeChecks=926`）。）

**定向驗證**　`m7-home-probe.ps1 -Family explore-trip`（兩輪）與 SelfTest；全部 85 列一次並 `-RequireComplete -SelfTest`（`rows=85 phases=170`；V17 (c) 改原生列時 86 列、`rows=86 phases=172`）；M7 段 `EntryTrip`。

**門檻**　只改測試、腳本與文件：一席審查＋定向＋同 SHA CI（aggregate `summaries=10 rows=85 phases=170`；V17 (c) 改原生列時 `summaries=10 rows=86 phases=172`）。之後的 T15 以最終 code pin 跑完整回歸。

**commit**　`test(m8): 正式端到端與 explore-trip 族`。

**結案（2026-12-09）**
- commit：Step 0 `5c593c7`（`test(m8): T13 審查 Minor`）→ `3f51701`（`test(m8): explore 族共用的 runner 狀態抽出`，D2 (a)，只搬移）→ `b7a8a64`（`test(m8): explore-trip 族與 V11 正式 A→B→C→A`，本體）→ `b681183`（`test(m8): T14 審查修正`，修正輪 1）→ `2bcaf71`（`test(m8): V11 一般門 READY 的等待上限`，修正輪 2；code pin；父是 T15 第一筆 `766a7e8`）。T14 的五筆都沒有改 `src/main`；T4 檔只有 `M7HomeClosurePhases.rows()` 加一行（依 Q1）；沒有加 mixin。
- 修正輪 2：`b7a8a64` 的同 SHA CI 48288228279 在 `EntryTrip` 段以 `GENERAL_READY_NOT_REACHED` 失敗：V11 GT 的一般門段等新宇宙 C 準備好只給 200 tick（比照的是 HOME 列 READY 的 200，選錯），CI log 顯示逾時當下 C 的 PREPARE 仍在預載、沒有錯誤或 WARN，同一 run 的 M5 A→B 段 NEW 準備用了 215 tick。改法是把 GT 的 `general_ready` 由 200 改成 `NEW_UNIVERSE_READY_TICKS` 1200（與同一案 M5 段的 `m5_resolved`、`m5_ready` 共用，值不變），原生第 8 列的 `homeReady` 由 2400 收緊為 `HOME_READY_TICKS` 1200（對照 M7 `formal-home-trip` 與 transfer 族；同一 run 的 restart-receipt 分片上最多用 37 tick）。這是 T14 新段的等待上限選錯，不是環境偶發；controller 決定修測試、不用 CI 單一 job 重跑。
- 列：上面列的 8 列（`windows.native` 86 列、172 phase）。條件式成立：aggregate `summaries=10 rows=86 phases=172`；Task 15 `-Rows 86 -Phases 172`。D3 實測與讀碼相同：第 1 列 RESTART_CLOSED，第 2～7 列 ALL_CROSSED。
- V11：GT 與原生都是正式操作 A→B→C→A。GT 前段依 spec V11（「不以 fixture 建列」）改成正式的 M5 A→B（草稿審查 I-3）：備稿原本沿用 fixture 造的 B，controller 判斷接受成偏離等於縮小驗收、要問使用者，所以照 spec 改寫（以 60 分鐘為限，實際在限內完成）；細節見 M8 note 的 T14 結案節。
- 與本節字面不同的地方（controller 的決定，不是使用者裁示）：
  - commit 分成三筆加修正輪兩筆（上面「commit」寫一筆）：Step 0 與只搬移的 helper 抽出各自獨立，讓審查逐筆核對。另有兩個上面沒有列的檔：新增 `G/M7ExploreRunBase.java`（D2 (a) 抽出的共用狀態）；`G/M7HomeCorridorGameTests.java` 的 `HomeEntry` 加一個正式建構子（不寫投影、不建列；不是 T4 檔）。
  - V11 GT 的 `tickLimit` 維持 4000：D5（controller 2026-12-09 的備稿裁示，不是使用者裁示）的字面是「V11 GT 延伸後總 tickLimit＝實測最長 ×1.5」（M8 SDD `progress.md` 的「Ruling（T14 備稿）」）；本機實測最長 335 tick（修正輪 2 的 batch 定向；×1.5＝502.5），照字面改成約 500 等於收緊。修正輪 2 的同席窄審指出 CI 上的 tick 數約為本機的 6 倍（`m5_ready` 本機 33、CI 215），V11 整案在 `2bcaf71` 的 CI 實測 997 tick（窄審原本估約 1000～2000），照字面改成約 500 必然失敗；維持 4000 不是放寬，是 controller 接受的偏離（審查 M-6），已告知使用者（2026-12-09 20:0x，controller 在對話中告知）。
  - 「C 出發後點 HOME 的列是 RecordVersion 2」：HOME 選定是非同步的，點門當下只核受理，RecordVersion 2 在選定 checked 之後核（草稿審查 I-1）。「EXISTING pool 可含 B」：兩案都在候選處理完之後核，比字面嚴——每一筆 EXISTING 都在凍結的 pool 內、不是 C，pool 含 B，EXISTING 至少一筆（草稿審查 I-4、審查 M-1）。
  - V11 GT 加「留在 A 的人親手關 A 門」一步：M5 旅程的終局讓 A 門開、上 latch，`homeTrip` 的前提（A 門關、沒有 latch）不成立；這是正式的玩家操作。
  - S2～S9 的 `-Only` 合併成三次跑（見 S2～S9）；負控數依實測：單份完整 826、`-Family explore-trip` 分片 88；門態十份彙總 926 由 CI 跑；family 八份 906 是推算，未驗。
- `EntryTrip` 段（V11 GT 多一段旅程）的 CI 估約 290～330 秒，低於 450 秒回報線：審查 M-5 改用既有 CI 實測（286、269 秒）加這一案的增量，實作報告以本機比值外推的 200～260 秒作廢；實測見 M8 note 的 T14 結案節。
- 人工清單 H01～H09 已寫，tracked 清單的狀態仍是「未執行」；執行在 Task 15：使用者 2026-12-09 20:3x 已同意由 Claude 代操作，結果由 T15 結案文件填入清單。
- 審查：草稿一席（實作開工前）修正後可實作，C0／I4／M9（M8 SDD `t14/draft-review.md`）；實作一席 Changes required，C0／I1／M6（`t14/review.md`）→ 修正輪 1 `b681183` → 同席窄審 Approved，C0／I0／M0；修正輪 2 `2bcaf71` → 同席窄審 Approved，C0／I0／M0（`t14/review.md` 末節）。
- 依本節門檻沒有完整回歸，T15 以最終 code pin 跑。同 SHA CI 與額度見 M8 note 的 T14 結案節。

### Task 15：收尾（比照 M7 收斂裁示第 5 條）

**規模** M｜**T4 檔** 否｜**審查** 規格、品質兩席並行（整分支）；文件一席｜**依賴** T1～T14 結案

**修改**　`docs/manual-acceptance/2026-12-06-m8-manual-smoke.md`、`docs/implementation-notes/2026-12-06-m8-continuous-travel.md`、`AGENTS.md`、本計畫、根目錄 `README.md`（都由 controller 寫）。README 要改：「M7 正規回程」節的出發規則、走廊門位與提示；補 Dead Chamber、M8 一般門，以及有 M8 列的存檔不能退回 M7 build；另加一段投影艙第一次出現的玩家說明：站在那個位置的玩家會死（所有模式），物品掉在艙內、可以撿回，沒有預警，不要停在艙體的同座標（T12A）。

- [x] 最終證據：最終 code pin 之後若只有 docs，沿用該 pin 的完整回歸與同 SHA CI；否則以最終 pin 重跑完整回歸。accept-check 正例 `-Rows 85 -Phases 170 -NegCount <實測> -M7Game '<實測>' -JUnit <實測>`（2026-12-09 使用者裁示；V17 (c) 改原生列時 `-Rows 86 -Phases 172`）、舊值負控各一次。（最終 code pin `531cf14` 之後只有本筆文件，沿用該 pin 的完整回歸與同 SHA CI：本機完整回歸 `run-all-63cb81bd…`（2 時 22 分）自然 `END ALL exit=0`；`m8-accept-check.ps1 -Rows 86 -Phases 172 -NegCount 826 -M7Game 'Main:36,Corridor:36,Select:28,Passage:24,HomeDoor:23,Entry:23,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10' -RecoveryPhases 25 -CollapsePhases 69 -JUnit 1338 -ExpectedHead 531cf14…`：正例 `ACCEPT_FAILS=0`、exit 0；舊值負控（`-Rows 64 -Phases 128 -NegCount 607`）`ACCEPT_FAILS=4 summary.m7native,native.rows,native.phases,native.negativeChecks`、exit 1；同 SHA CI run 48323375571（`531cf14`）attempt 1 的 12 個 job 全 success。條件式照「V17 (c) 改原生列時」那一組，`-Rows 86 -Phases 172`；見變更紀錄「T15 結案時的調整」。）
- [x] 交付負控：既有 SelfTest 與 ci-rule fixture 已涵蓋的不重做；只補沒涵蓋的（例如「漏 H 列」以收尾人工核對）。CI fixture：對最終 root 跑各段驗證 step 的正例、`Final` 正例與缺一段的負例（第 2 節的指令）。（「漏 H 列」以收尾人工核對：人工清單 H01～H09 每列都有結果（H04 未驗，理由照實）。CI fixture：對 `run-all-63cb81bd…` 的十段（Main～ExploreTrip）各跑 `ci-rule-check.ps1` 的 M7 fixture 正例與 `-Mutation drop`（拿掉該段 XML 的第一個 testcase）：正例十段都是 `M7_CI_FIXTURE verdict=PASS`（各段 `M7_VERIFIED PASS` 的案數與 SUMMARY 相同），drop 十段都是 `verdict=FAIL`（`M7_GAME_SET`）；`Final` 正例（十段 root）PASS，少給 `ExploreTrip` root 時 FAIL（`M7_CI_SEGMENT_FINAL_PROOF：ExploreTrip root 缺席（.superpowers/m7-exploretrip）`）；22 個都如預期（M8 SDD `t15/negctl.ps1`、`t15/negctl.log`）。其他交付負控由既有 SelfTest 與 ci-rule fixture 涵蓋，不重做；「漏 H 列」由本筆人工清單核對（九列都有結果）。）
- [ ] 整分支審查：範圍 `acec10f..<最終 pin>`，規格、品質兩席並行一輪；另逐點讀碼確認 T3 追溯表中沒有測試能觀察的遷移點。C／I 回 owning task，production 修正重跑完整門檻；Minor 記入 M8 note 技術債表。（不勾：成果已完成，但範圍與字面不同。規格、品質兩席並行一輪的範圍是 `acec10f..766a7e8`（當時的最終 code pin 候選），都是 Approved with minor，C0／I0；之後的四筆各自另有審查：`2bcaf71` 由 T14 修正輪 2 的同席窄審（C0／I0／M0）；`49234af`、`eb2ed55`（production）由 H05 的規格、品質兩席窄審（規格 C0／I0／M3；品質 C0／I1）；`531cf14`（修正輪 1）只由提出 I-1 的品質席窄審（C0／I0／M1，I-1 ADDRESSED，規格席 M-3 同時關閉；M7 加速規則：fix round 只由提出的那一席窄審）；沒有對 `acec10f..531cf14` 再做一輪整分支審查。規格席另逐點讀 `766a7e8` 的 T3 追溯表：「有差別但沒有案能觀察」的 5 點（`efef17c` 的 CPM :1184、:1584、SSM :1315、複製點 SRM :602、CPM :1153）極性與複製方式都正確，其餘類別都有指定的 mutation 被殺，結論是沒有「測試能觀察、卻沒有測試」的遷移點；`eb2ed55` 的 diff 只在送出關門提示之後記下玩家與 tick、另加一個讀取方法，不碰 `HomeSessionRecord` 的複製點與 `selected()` 判斷（T15 文件審查讀 diff 核對）。C／I 都沒有；Minor 都記入 M8 note 的技術債表。）
- [ ] 人工 smoke（第 8 節）：開始前問使用者代操作；只用新建的專用測試世界，世界與證據放 repo 外。（不勾：九列都有結果（H04 未驗、H05 修正後重驗 PASS）；單人世界建在工作樹的 `run/`（gitignored），repo 外只有整份複本，與字面「世界放 repo 外」不同（比照 M7 T8 從嚴不勾）。開始前已問：使用者 2026-12-09 20:3x 原話「人工 smoke 由你代操作，繼續」；controller 的讀法是只限 M8 T15 這一輪（含 H05 修正之後的重驗），比照 M7 不列常駐規則。2026-12-09 由 Claude 代操作兩輪：單人開發 client（新建世界 `QC-M8-SP-20261209`，在工作樹的 `run/client-base`，收尾與重驗之後各有一份整份複本在證據夾）與 repo 外的 release dedicated 伺服器（新建世界 `QC-M8-MP`）加兩個開發 client；H01～H03、H06～H09 PASS，H05 第一次 FAIL、修正之後重驗 PASS，H04 未驗（見下方「結案」）。證據在 repo 外 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-09-m8\`；結果與證據逐列填在 `docs/manual-acceptance/2026-12-06-m8-manual-smoke.md`。）
- [x] 文件：根目錄 `README.md` 的玩家說明與不可降版說明；note 結案節只記最終證據、各片審查結論、額度與止損；一個起草加一席審查；正常 push，同 SHA CI 的 Windows 各 job success。（根目錄 `README.md`：「M7 正規回程」節標「M8 起」的出發規則、走廊門位與提示，新的「M8 連續穿越」節（Dead Chamber、一般門、投影艙第一次出現、不可降版、管理員說明），「不可降版與存檔檔案」段加一句；本筆另改人工清單、M8 note（結案節只記最終證據、各片審查結論、額度與止損）、AGENTS 與本計畫；一個起草加一席審查（一席審查修正後可提交，C0／I2／M10（M8 SDD `docs-t15/review.md`）；I-1、I-2 與 M-1～M-10 都在本筆修正，第 3、4 框依審查改為不勾；不做複審（M7 加速規則，controller 的決定））。本筆文件的同 SHA CI 在 commit 之後才有，比照 M7 T8（M7 plan :424）不在本筆勾，讀回之後由下一筆文件處理。整合狀態文件（2026-12-10）：`197a132`（T15 結案文件）已正常 push，同 SHA CI 48453800363 attempt 1 的 12 個 job 全 success，依此勾選。）
- [ ] main ff-only、tag `m8`、worktree 退役：各自另問使用者。（T15 結案時還沒問；完成定義 (d)，是下一步。M7 的做法是三題分別問，見 AGENTS「M7 整合與工作樹退役專屬裁示」。整合狀態文件（2026-12-10）：已問，三題都選建議項（AGENTS「M8 整合與工作樹退役專屬裁示」）；main 已 `--ff-only` 前進到 `197a132` 並 push、tag `m8` 已建立並 push；不勾：工作樹在整合狀態文件 push 之後才退役，本筆寫成時還沒完成，結果由下一個 milestone 開工時的文件記錄。）

**結案（2026-12-10）**
- commit：`766a7e8`（`docs(m8): T12A 窄審的 production Javadoc`，`ProjectionArrival.java`、`ProjectionWriter.java` 只改註解）→ `49234af`（`test(m8): H05 Dead Chamber 提示不被蓋掉（RED）`）→ `eb2ed55`（`fix(m8): Dead Chamber 提示不被門切換字句蓋掉`；production 最後一筆）→ `531cf14`（`test(m8): H05 consume 判定兩個條件的測試`，修正輪 1；最終 code pin）→ 本筆文件。中間的 `2bcaf71`（T14 修正輪 2，父是 `766a7e8`）與 `59a1d03`（T14 結案文件）屬 T14。T15 沒有改 T4 檔，沒有加 mixin、相依或 lang 字句；GameTest 案名與各段案數不變。
- H05（本節沒有列，controller 的決定，不是使用者裁示）：人工 smoke H05 FAIL，controller 判定為 production bug（spec D-26 的提示玩家看不到），在 T15 修正，不回 owning task T6（引入的是 T6 的 `8594a68`）；走 production 的完整門檻：具名 RED（`Entry` 4 案、`ExploreTrip` 2 案 `CLOSE_HINT_OVERWRITTEN`）、mutation m1～m4 都殺掉並逐位元還原、focused（`Entry`、`ExploreTrip`、`HomeDoor`、`ExploreDoor` 四段與三個 JUnit 類別）、規格與品質兩席窄審（修正輪 1 只由提出 I-1 的品質席窄審，M7 加速規則）、最終 pin 的完整回歸與同 SHA CI；`entry_unverified`、`chamber_busy` 同一個機制一併修。細節見 M8 note 的 T15 結案節。
- 整分支審查：規格、品質兩席並行一輪，範圍 `acec10f..766a7e8`（當時的最終 code pin 候選），都是 Approved with minor，C0／I0（規格 M2、品質 M4；M8 SDD `t15/review-spec.md`、`t15/review-quality.md`）；之後的四筆各自另有審查：`2bcaf71` 由 T14 修正輪 2 的同席窄審（C0／I0／M0）；`49234af`、`eb2ed55`（production）由 H05 的規格、品質兩席窄審（規格 C0／I0／M3；品質 C0／I1）；`531cf14`（修正輪 1）只由提出 I-1 的品質席窄審（C0／I0／M1，I-1 ADDRESSED，規格席 M-3 同時關閉；M7 加速規則：fix round 只由提出的那一席窄審）。規格席的 T3 追溯表逐點讀碼見上方核取框；Minor 的去處見 M8 note 的 T15 結案節（都記入技術債表）。
- 人工 smoke：H01～H03、H06～H09 PASS；H05 第一次 FAIL（原艙拆除後在 B 按 Controller 關門，「原艙已拆除，這座投影艙不能再出發。」被 Controller 自己的門切換字句蓋掉）→ controller 判定為 production bug、在 T15 修正（`49234af` RED、`eb2ed55` 修正、修正輪 1 `531cf14`；`entry_unverified`、`chamber_busy` 同一個機制一併修；不改 spec、不改字句，controller 的決定，不是使用者裁示）→ 重驗 PASS；H04 未驗：後半「檢查失敗之後兩人都可以再選」已觀察到，前半做不出來（回家門的檢查在下一個伺服器 tick 內就結束，試了 9 次都沒有重疊；受理不寫 log，不記 FAIL），前半由 GameTest `M7ExploreCorridorGameTests.home_hold_rejects_others_with_message` 與原生第 3 列 `explore-home-select-pending` 的 `otherToldHomeSelecting` 涵蓋。
- accept-check：`m8-accept-check.ps1 -Rows 86 -Phases 172 -NegCount 826 -M7Game 'Main:36,Corridor:36,Select:28,Passage:24,HomeDoor:23,Entry:23,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10' -RecoveryPhases 25 -CollapsePhases 69 -JUnit 1338 -ExpectedHead 531cf14…`：正例 `ACCEPT_FAILS=0`、exit 0；舊值負控（`-Rows 64 -Phases 128 -NegCount 607`）`ACCEPT_FAILS=4 summary.m7native,native.rows,native.phases,native.negativeChecks`、exit 1。
- 核取框：勾 2 個，其餘 4 個在行末註明不勾的原因。

---

## 6. 驗證接線與時間估算

### 6.1 GameTest 段與建段時間表

- 類別與段（依 Q2 建議的方案 A）：

  | 類別（案數） | 段 | 實作的 task |
  | --- | --- | --- |
  | `M7ExploreDepartureGameTests`（10） | 既有 `Entry` | T6、T13 |
  | `M7ExploreCorridorGameTests`（22） | 新 `ExploreSelect` | T7、T8 |
  | `M7ExploreDoorGameTests`（15） | 新 `ExploreDoor` | T9、T10 |
  | `M7ExploreTripGameTests`（10） | 新 `ExploreTrip` | T10、T11、T12A |
  | `M7ExploreSealGameTests`（8） | 既有 `EntryTrip` | T11 |
  | `M7ExploreSourceGameTests`（6） | 既有 `Passage` | T12 |

- 建段時間表（技術席 I-2：驗證工具不接受沒有類別或列了未宣告類別的段，`m7-ci-gametest.ps1:57`、:62、:67，`M4LegacyGameTestFilterMixin.java:83-85`、:91-93；所以每段要在它第一個類別出現的 task 才建）：

  | 時間點 | 動作 | 段名守門字串（`build.yml` :55、:177） |
  | --- | --- | --- |
  | T6 | `M7ExploreDepartureGameTests` 放進既有 `Entry`（不加段） | 不變 |
  | T7 | test commit 先把 `M7ExploreCorridorGameTests` 暫放 `Entry`；CI commit 建 `ExploreSelect` 並移入 | `…,EntryTrip,ExploreSelect` |
  | T9 | `M7ExploreDoorGameTests` 先暫放 `ExploreSelect`；CI commit 建 `ExploreDoor` 並移入 | `…,ExploreSelect,ExploreDoor` |
  | T10 | `M7ExploreTripGameTests` 先暫放 `ExploreDoor`；CI commit 建 `ExploreTrip` 並移入 | `…,ExploreDoor,ExploreTrip` |
  | T11 | `M7ExploreSealGameTests` 直接放既有 `EntryTrip`（不加段） | 不變 |
  | T12 | `M7ExploreSourceGameTests` 直接放既有 `Passage`（不加段） | 不變 |

- 每筆建段的 CI commit 要同時改（比照 M7 T6-1、T6-4、T7-1）：
  - `S/m7-inventory.json` 的 `gametestSegments`（新段附在最後）；
  - `.github/workflows/build.yml` 的 `m7-validation`：「執行 M7 <段> 段 GameTest」（`-Segment <段> -OutputRoot .superpowers/m7-<段小寫>`，20 分）、「確認 M7 <段> 段精確集合與隔離」（`-VerifyOnly -SelfTest`，10 分），兩者都是 `if: ${{ !cancelled() && matrix.platform == 'Windows' }}`；artifact `m7-<段小寫>-<平台>`（`if: ${{ always() && matrix.platform == 'Windows' }}`）；:55 與 :177 的段名守門字串；
  - `S/ci-rule-check.ps1` 的 :36（`-M7Segment` ValidateSet）與 :93（`$m7Steps` 表，加上新段驗證 step 的名稱）；
  - `S/m7-ci-gametest.ps1` 只改註解（段名從清單讀，邏輯不變）；`run-all.ps1` 依清單自動接段（:266-279、:600）；
  - `S/README.md` 新增或更新一節，記分配、預期數字與 450 秒回報線。
  - 一席審查；定向：新段的 `ci-rule-check` 正例與 `-Mutation drop` 負例、`Final` 正例與缺新段的負例、`gates.ps1 -Mode M7GameTest -M7Segment <新段>` 一次。
- 不得用空段 PASS；Ubuntu 在新段各留一行 `M7_SEGMENT_PLATFORM_SKIP`。
- push 與 CI 採計（技術席 fix1 新 M-2）：新類別暫放既有段時，那一段的 CI 秒數會暫時偏高。例如 T9 若單獨 push production commit，`ExploreSelect` 暫時有 22＋7 案，約 60＋29×9.2＝327 秒，×1.47 約 480 秒，會越過回報線。所以 T9 的 production commit 與建段的 CI commit 一起 push，結案採計 CI commit 的同 SHA CI（它包含 production pin 的程式）。之後同類情形（新類別暫放、建段 commit 緊接在後）照辦；T7、T10 也可照辦。

### 6.2 CI 秒數的估算方法

- 資料：M7 結案的同 SHA CI 46702435007（`c1bcd9b`）Windows `m7-validation` 各段的執行 step 秒數與案數：Main 300（36 GT＋96 JUnit）、Corridor 276（37）、Select 243（28）、Passage 188（18）、HomeDoor 271（23）、Entry 187（15）、EntryTrip 134（6），Scale 224；本機 `run-all-60e798f0…` 的同段秒數 Main 170.0、Corridor 115.0、Select 107.5、Passage 90.3、HomeDoor 125.4、Entry 87.0、EntryTrip 62.3（M7 note「最新：T7 結案」節）。同一 run 的 job 起訖（技術席以 `gh run view` 唯讀讀回）：`m7-validation (windows-latest, Windows)` 34 分 14 秒；`m7-home-native` 的 `corridor` 片 11 分 42 秒、`restart-receipt` 片 11 分 32 秒。
- 模型：段的 CI 秒數 ≈ O＋Σ cᵢ。O 是固定開銷（Gradle、testmod 編譯、開服、停服），取 60 秒；它取得越低，反推的每案秒數越高，所以對新段的估計偏保守。每案秒數 c 由性質最接近的 M7 段反推：c＝(段秒數－60)／案數：
  - 短案（入口、提示）：Entry，8.5 秒；
  - 選門、門、封存與通道：HomeDoor，9.2 秒（M7 的封存案也在 HomeDoor；比 Select 的 6.5 秒保守）；
  - 長案（多步驟旅程）：EntryTrip，12.3 秒；含 NEW 宇宙物化的完整旅程，以及要重試才結束的封存案（V07、V13 走完、V14(a)、V14(b) 走完、`writer_fault_seals_retryable_then_recovers`、`unreadable_seal_then_invalid_becomes_permanent_after_restart`）以 2 倍，24.6 秒計。
- 慢 runner 係數：T7 期間各段的最高值／最終值，多數在 1.24～1.31（Main 378／300、HomeDoor 356／271、Passage 238／188），最高的是 Select 357／243＝1.47（單一 run）。表中以 1.31 為一般慢 runner，1.47 為極端。
- 估算（方案 A）：

  | 段 | 估算 | 一般值 | ×1.31 | ×1.47 |
  | --- | --- | --- | --- | --- |
  | `Entry`（−2 案、＋9 案） | 187－2×8.5＋9×8.5 | 247 | 323 | 362 |
  | `ExploreSelect` | 60＋22×9.2 | 262 | 344 | 386 |
  | `ExploreTrip` | 60＋6×24.6＋3×12.3＋5×9.2 | 291 | 381 | 427 |
  | `ExploreDoor` | 60＋15×9.2＋6×12.3 | 272 | 356 | 400 |
  | `EntryTrip`（V11 延長） | 134＋24.6 | 159 | 208 | 233 |
  | `Corridor`（−1 案） | 276－5.8 | 270 | 354 | 397 |
  | `Main`（＋約 80 個 JUnit，估 15 秒） | 300＋15 | 315 | 413（Main 自己的最高係數 1.26：397） | 463 |

  2026-12-08 起分配改變，`ExploreTrip`、`ExploreDoor`、`EntryTrip`、`Passage` 的估計以各 task 備稿與實測為準。Main 已是最高的段，加 JUnit 會更接近回報線；若某次 CI 實測超過約 450 秒，依 [R⑥] 先報使用者，不自行移案。
- `m7-validation` Windows job：現行 34 分 14 秒；段的執行 step 增加約 925 秒（三個新段約 825 秒，加上 Entry、EntryTrip、Main 的增量），再加三組驗證 step，一般約 52 分；慢 runner ×1.47 約 76 分，低於 job 的 90 分鐘上限。第一次 CI 核實測。
- M7 的入場改建 M8 列之後，既有段的案例會多出候選追加的時間（推論：每頁一次 checked 寫入，影響小）；T6、T7 結案時以 CI 實測核對。

### 6.3 原生列與 SelfTest

- 列數：M7 65 列＋T13 的 12 列＋T14 的 8 列＝85 列、170 phase（2026-12-09 使用者裁示 T13 加 1 列；V17 (c) 若改原生列再 +1，86 列、172 phase）。
- SelfTest 負控（README「65 列時的負控數」的公式，P_x、P_t 是兩個新族的族負控，各上限 20）：
  - 單份完整：2＋3＋8＋8×85＋18＋32＋35＋14＋P_x＋P_t＝792＋P_x＋P_t，最多 832；
  - 門態彙總（CI，summary 數 8＋2＝10）：2＋3＋8＋10×10＋8×85＋18＋32＋35＋14＋P_x＋P_t＝892＋P_x＋P_t，最多 932（86 列時兩者各再加 8）；
  - 都低於使用者訂的每次 1000 個；SelfTest 時間以 65 列實測（單份 4.7 秒、彙總 11.5 秒）外推約 15 秒以內，低於 120 秒。
  - P_x 或 P_t 若必須超過 20，或彙總會超過 1000 個，先問使用者。
- CI（依 Q3 建議的方案 1，不新增分片）：
  - `explore` 族併入 `corridor` 片：676＋12×68（corridor 片每列 67.6 秒）≈1492 秒（2026-12-09 加 1 列之後）；
  - `explore-trip` 族併入 `restart-receipt` 片：660＋8×105（transfer 片每列 105 秒）≈1500 秒；
  - 慢 runner 係數改用 corridor 片自己的實測範圍：676 秒（T7 最終）到 1192～1223 秒（T6 期間，README :1216），比值約 1.81。以此估最壞約 2700 秒（45 分；corridor 片 12 列的 1492 秒乘 1.81，11 列時是 1424 秒乘 1.81 的 2577 秒、43 分）與 2715 秒（45 分），低於執行 step 的 60 分鐘與 job 的 90 分鐘。（2026-12-09 更新：以 step 實測重估，corridor 片 12 列時慢的 runner／極端約 49／54 分，13 列約 51／56 分，仍低於 60 分；M8 SDD `t13/prep.md` 第 2 節。實測超過約 50 分時先報使用者。）
- run-all：`S/run-all.ps1` 的 65／130 硬編改為 77／154（T13）、85／170（T14）（V17 (c) 改原生列時各 +1）；`SUMMARY` 的 `m7native=COMPLETE:<列數>` 跟著改。兩個 task 都以 T13 S14 的做法核對常數。

### 6.4 本機完整回歸的時間

- M7 65 列 2288.4 秒（每列約 35 秒）。新 20 列（2026-12-09 使用者裁示加 1 列）估每列 35～45 秒，共約 12～15 分鐘；`m7-home-native` step 約 50～53 分鐘。新 GameTest 段本機約 6～7 分鐘。完整回歸總時長原估約 2 小時 25 分；2026-12-09 更新為實測：2 時 26 分（`bb4634a`）～3 時 49 分（`b10f596`，機器慢）。

### 6.5 accept-check

- `S/m8-accept-check.ps1`（T1）在每個 production task 的完整回歸之後跑正例；列數、phase、負控數、`m7game` 字串與 JUnit 總數由當時的預期值給。T15 另跑一次舊值負控，必須以具名項目失敗、exit 1。

---

## 7. 待使用者知悉與待使用者裁示（plan 審查清零後、實作前一次問）

> 2026-12-07 已裁示：Q1「同意兩檔（建議）」、Q2「加三段（建議）」、Q3「併入既有分片（建議）」、Q4「同意（建議）」、Q5「同意這節勘誤（建議）」。另一題 Step0 CI 重跑的「環境證據」讀法，使用者選「算，可以重跑（建議）」。題目與選項說明原文見 M8 note「plan 採用與使用者裁示（2026-12-07）」節；下列各題保留提問時的內容。

### 7.0 待使用者知悉（不必裁示）

- **測試名稱裡的「M7」**：M8 的新測試類別叫 `M7Explore*`，CI 的 step 也沿用 `m7-*` 的名稱。這是為了沿用 M7 已驗過的驗證工具，不必另改工具（[P-1]）；名稱裡的 M7 指驗證工具，不指 milestone。
- **中間版本不能試玩**：M8 分 16 片做，T12A 結案之前，feature 分支上的版本玩法不完整（例如能選一般門，但旅程還走不完，艙會一直忙碌）。這些版本不會合併 main；你若要在中途試玩，請先問，會先說明當時的狀態（[P-6]）。（2026-12-08 更新：告知使用者時是「15 片、T12 結案之前」；T12A 是使用者 2026-12-08 裁示新增的一片。）
- **新增的測試數**：逐項列案後，M8 的 GameTest 約 66 案、原生 19 列（2026-12-09 使用者裁示加 1 列，現為 20 列），比 spec 起草時粗估的 30～40 案多。（2026-12-08 更新：66 是告知使用者時的原數；現行案數以 6.1 的表為準，寫入時合計 71 案：T5 結案時 `M7ExploreDepartureGameTests` 9→10，T8 結案時依備稿把旅程的 14 案改成 `M7ExploreTripGameTests` 9 案加 `M7ExploreSealGameTests` 8 案（T10 多 2 案、T11 多 1 案），T12A 再加 1 案。）
- 另有一題（Step0 CI 重跑的「環境證據」讀法，M8 note「Step0 的同 SHA CI」節）由 controller 一起問，本計畫不處理。

### Q1　修改 M7 的「T4 檔」

M8 要改下面兩個 T4 檔；其他 T4 檔不改。

| 檔 | 在哪個 task | 改什麼 | 理由 |
| --- | --- | --- | --- |
| `src/main/java/dev/quantumchamber/collapse/HomeClosure.java`（遊戲程式） | T9 | 「是否已選門」的判斷改用新的謂詞，讓一般門列也能結案（`decide` :164、`participantClose` :182、`onEntryStopped`、開服收尾 :131-137、:500-505）；封存原因的讀取改用新的存取方法（:137、:203、:504）；一般門列結案時送 M5 的「量子通道已關閉。」 | 經一般門前往下一個宇宙的旅程，終局要和 M7 回家一樣：先改當站門、存檔、留單 SID 收據，再解除同艙占用（spec D-5）。這套流程只在 `HomeClosure`。 |
| `src/testmod/java/dev/quantumchamber/gametest/M7HomeClosurePhases.java`（測試程式） | T13、T14 | `rows()` 各加一行，把 M8 的兩族原生列接上 | 原生 probe 的完整列表只有這一處；M7 的 corridor、transfer、entry 族也是這樣接上的。 |

- 只讀使用、不改：`M7HomeCloseWindowMixin`、`M7HomeReceiptWindowMixin`（結案縫隙的切點）、`M7NativeSaveFault`（寫出故障注入，原生列）。
- 不改：`HomeRootFence`、`HomeRootTickets`、`M7HomeClosureGameTests`、`M7HomeChainPhases`、`M7HomeFenceStartupProbe`。
  - A 被拆除後在走廊點 HOME 門，現行程式在借原艙檢查票時就靜默失敗、沒有提示；M8 的修正放在 `SuperpositionSessionManager`（借票之前先判斷原艙已拆除，送「原艙已拆除或身分不符，無法回程。」），所以不必改 `HomeRootTickets`。
  - 停用從投影出發時的原艙檢查之後，`HomeRootTickets` 原本的出發檢查分支保留不動（A 出發也用到同一組方法）。
  - 實作中若發現必須改，改之前另問。

選項：
1. **同意兩檔照上表修改（建議）**：一般門旅程沿用 M7 已驗過的收尾流程，改動集中在既有的判斷點。
2. 只同意 `HomeClosure`：原生列改掛在其他非 T4 檔的列表後面。不建議：列表的來源變成兩處，原生 probe 的完整性檢查要另外處理。
3. 都不同意：一般門旅程沒有可沿用的收尾流程，要改 spec 另設計終局。

### Q2　M8 的 GameTest 要不要加 CI 段

M8 預估新增約 66 個 Windows GameTest（spec 起草時粗估 30～40 個，本計畫逐項列案後重算）。依 M7 結案 CI 的實測反推（估算方法見 6.2），全部放進既有段會讓多段超過約 450 秒的回報線。

| 方案 | 分配 | 各段估計（一般值／慢 runner ×1.31，秒） |
| --- | --- | --- |
| **A. 加三段（建議）** | 出發類 9 案併入既有 `Entry`；新段 `ExploreSelect`（選門 22 案）、`ExploreTrip`（旅程與封存 14 案）、`ExploreDoor`（門、終局 15 案與 SOURCE 6 案） | Entry 247／323；ExploreSelect 262／344；ExploreTrip 291／381；ExploreDoor 272／356 |
| B. 加四段 | 同 A，但 SOURCE 另成 `ExploreSource` 段 | ExploreDoor 198／259；ExploreSource 134／175；其餘同 A |
| C. 加兩段 | `ExploreSelect`；旅程、門、SOURCE 合成一段 | 合成的那段約 502／658，會超過回報線 |

- A 在極端的慢 runner（×1.47）下最高約 427 秒，仍低於回報線。CI 的 `m7-validation` 多 6 個 step，job 總時間由現行約 34 分增加到約 52 分（慢 runner 約 76 分），上限 90 分鐘。
- B 各段更低，但多一段的固定開銷（約 1 分鐘）與 3 個 step。
- 三段一次問，但分三次建：每一段在它的第一個測試類別出現的那一片才建（T7、T9、T10），各自一筆 CI 改動、一席審查，比照 M7 加段的做法（6.1）。

### Q3　原生列、SelfTest 與 CI 分片

- 新增 19 列（84 列、168 phase；2026-12-09 使用者裁示 T13 加 `explore-unreadable-invalid`，現為 20 列、85 列、170 phase）：`explore` 族 11 列（spec V16 的狀態窗口），`explore-trip` 族 8 列（三個移動存檔窗口、四個結案縫隙與 V11 的正式旅程）。
- SelfTest 負控：單份完整最多約 824 個、CI 門態彙總最多約 924 個（2026-12-09 加 1 列之後約 832／932，見 6.3），都低於你訂的每次 1000 個；時間估約 15 秒以內，低於 120 秒（6.3）。不需要放寬。
- CI 怎麼跑這 19 列：

選項：
1. **不新增分片（建議）**：`explore` 族併入既有 `corridor` 片，`explore-trip` 族併入既有 `restart-receipt` 片。兩片的執行 step 估約 24～25 分鐘；以 corridor 片自己的實測波動（最慢約 1.81 倍）估最壞約 43～45 分鐘，低於 60 分鐘上限；不增加 CI job。整個 run 的完成時間約多 4 分鐘。
2. 新增兩片 `explore`、`explore-trip`：各約 12～14 分鐘（最壞約 23～25 分鐘），整個 run 的完成時間不變，但多兩個 CI job。
3. 新增一片放 19 列：約 26 分鐘（最壞約 48 分鐘），多一個 CI job。

### Q4　既有測試的移除與改寫（spec §13 與勘誤節）

M8 依你第 9 題「不檢查，點 HOME 才查」取消了從投影出發時的原艙檢查（START_CHECK），出發也改成一步完成（不再有「等原艙檢查」的暫時狀態）。所以下列 M7 測試要改。範圍是以 grep 盤點全部 testmod、JUnit 與原生列後的結果（逐處分類見 plan T6）；第 13 節原本漏列的部分寫在 spec 的勘誤節（Q5）。

- **移除 3 案**（測的是已取消的出發檢查）：`M7HomeEntryGameTests.entry_start_check_rejection_waits_for_reclose`、`entry_start_check_timeout_and_reload_wait_for_retrigger`、`M7HomeCorridorGameTests.start_check_released_on_reload_and_timeout`。它們的其他斷言由新案接手：出發不取票由 V02，點 HOME 被拒後放開由 V05(3)、V13，逾時由 V05(4)，`/reload` 由 V05(9) 與既有的 `select_check_released_on_reload`，舊記號的清除由 V17。
- **移除子情境**（測的也是已取消的出發檢查）：`entry_start_messages_follow_root_status` 的出發檢查逾時、`/reload` 與檢查票讀取故障三個子情境；`door_close_paths_keep_origin_flag_and_survive_callback_failure` 的出發提示與檢查票讀取故障；正式旅程案中「受理之後重試記號為真」一句（M8 不再設這個記號）。各案的其他斷言保留。
- **改寫、斷言保留**：
  - 原艙拆除時（`entry_start_messages_follow_root_status` 的 DESTROYED 子情境）改成斷言「不能出發，提示原艙已拆除」，依你第 7 題；原艙斷電、停用、結構不完整三個子情境照 spec 第 13 節：出發成功，點 HOME 時收到原因。
  - 讀「出發等待中的暫時編號」的地方，改讀 journal 列的編號，例如 `entry_closure_latches_b_until_player_recloses` 解鎖後的新出發（它的 latch 斷言全部保留）；比較器「等原艙檢查（7）」改成「已出發（7）」。
  - 兩個故障注入案改到同步出發的釋放點，原本的兩個斷言（checked ARMING 後不留沒有 runtime 的列、未確認收斂前保留鎖）保留；另兩個出發寫入被隔離、被拒的案，注入點改到同步出發中，「收斂或被拒時解除占用」的斷言保留。
  - 走廊門位與 journal 全等的三案，改成 spec §13 的精確替換：「除 `Explore.CandidateLedger` 外全等，且 ledger 只含合法、非 HOME key 的 entry」。
  - `M7HomeEntryTripGameTests` 四案改等 ARMING，重新關門、`/reload`、開服與停服的斷言保留；`formal_projection_trip_uses_real_controls` 延伸為 A→B→C→A（V11）。
- **原生列數不變**：`formal-home-trip`、transfer 族、corridor 族與 `b-reentry-after-enable` 只改預期。實作中若發現必須減少原生列，先問你。

選項：
1. **同意依 spec §13 與勘誤節處理（建議）**：被移除的是你裁示取消的行為，其他斷言都有新案接手或保留；原生列數不變。
2. 保留被移除的 3 案與子情境，改成「投影出發不再檢查原艙」的反向斷言：測試數不減，但和 V02 重複。

### Q5　spec 的勘誤（文末「勘誤（待使用者裁示）」節）

plan 審查發現 spec 第 13 節有一處和你第 7 題的裁示矛盾、還有幾處漏列。依規則，改 spec 要先問你；這一節在你同意之前不生效。

- **E-1**：第 13 節寫「A 為 LOW／DISABLED／DESTROYED／INVALID 時都出發成功」。其中 DESTROYED（原艙被拆除）照你第 7 題「A 被拆除後，這座艙所有投影都不能再出發」，應該是「不能出發、提示原艙已拆除」。勘誤把這個子情境改成斷言拒絕出發（承接 V03）；其他三個子情境不變。
- **E-2**：第 13 節漏列了 10 處依賴「出發時的原艙檢查」或「出發等待中暫時狀態」的既有案例（詳見勘誤節的表）。勘誤逐案寫明：哪些只換讀法、哪些移除已取消行為的步驟、保留哪些斷言。範圍與 Q4 一致。

選項：
1. **同意這節勘誤（建議）**：讓 spec 與你第 7 題、第 9 題的裁示一致，測試改寫的範圍也完整寫進 spec。
2. 只同意 E-1：E-2 的 10 處改寫不寫進 spec。不建議：實作時仍要做這些改寫，spec 與實際範圍會不一致。
3. 都不同意：原艙拆除時，舊測試照 spec 原文改成「出發成功」，會與 V03 互相矛盾，要另行決定。

---

## 8. 人工 smoke（T15，Claude 代操作，開始前另問使用者）

只用新建的專用測試世界；HEAD、release JAR SHA-256、按鍵與畫面、兩端比較器、玩家位置與 log 記在清單，證據放 repo 外。

| ID | 做法 | 預期 |
| --- | --- | --- |
| H01 | 單人：A 出發選一般門到 B；在 B 親手關門出發，點一般門越膜到 C；之後存檔退出重進，再完全重啟。 | B 走廊有候選門與一扇 HOME 門；有膜與到達提示；C 與 B 同座標；重登與重啟後仍在實際存下的世界。 |
| H02 | 從 C 親手關門出發，點 HOME 門越膜。 | 回 A 同座標，看到「已回到原本世界。」；A 的箱子內容不變。 |
| H03 | A 斷電，從 B 出發，點 HOME，再改點一般門。 | 出發時沒有「正在檢查原艙…」；點 HOME 收到 A 斷電的原因；一般門照常。 |
| H04 | 兩人：P1 點 HOME 時，P2 點一般門；之後讓 A 檢查失敗。 | P2 看到「已有人在選回家門」；檢查失敗後兩人都可以再選。 |
| H05 | 創造模式拆除 A，之後在 B 親手關門。 | B 不出發，比較器 0，提示「原艙已拆除，這座投影艙不能再出發。」。 |
| H06 | 在 C 的艙內放有物品的箱子，之後由別站抽到 EXISTING 回到 C。 | 箱子內容保留；外殼與門已修補。 |
| H07 | release JAR 的 dedicated 伺服器，mods 只有 Fabric API 與 release JAR；實跑 B→C 與 C→A。 | mod 清單沒有 testmod、沒有 mixin 錯誤；兩趟都成功。 |
| H08 | 從 B 抽到 SOURCE 門（留在當站）。 | 大家回到 B，B 門打開，看到「量子態塌縮。」。 |
| H09 | 兩人。甲在一個平行宇宙裡，站在乙那座艙的同座標，背包裡放幾樣可辨認的物品。乙從自己在主世界的艙出發，抽到那個宇宙。另以創造模式與旁觀模式各試一次，各記錄死亡畫面。 | 乙的投影艙出現時有粒子，沒有預警。甲當場死亡，死亡訊息是「…被憑空出現的投影艙壓死了」。甲重生之後走回去，物品都在投影艙內、撿得回。創造與旁觀也會死；旁觀者重生後物品還在身上。 |

## 9. 完成定義與驗收索引

- 完成定義照 spec 11.3（M8 note ⑤ 的四件事）：(a) 正常操作的 B→C 與任一站回 A，看得到提示（自動證明 V11，人工 H01、H02）；(b) 最終 code pin 的本機完整回歸自然 `END ALL exit=0`，同 SHA CI 的 Windows 各 job 全 success；(c) 人工 smoke 有結果；(d) main ff-only 與 tag `m8`（各自另問）。不在這四件事裡的工作，除非是審查的 Critical／Important，一律不做。
- V 對應：

  | V | task | V | task |
  | --- | --- | --- | --- |
  | V01 | T2（複製方法 T3） | V12 | T11 |
  | V02、V03 | T6 | V13 | T8（HOME 鎖住）、T10（走完） |
  | V04 | T5（JUnit）、T7（GT） | V14 | (a)(d) 與 (b) 走完 T11；(b) 選門 T8；(c) T9 |
  | V05 | T8 | V15 | T11（UNIVERSE）、T12（SOURCE） |
  | V06 | T7（發佈與凍結）、T8（`/reload` 之後選定） | V16 | T13（`explore`）、T14（`explore-trip`） |
  | V07、V08 | T10 | V17 | T2（JUnit）、T6、T13 |
  | V09 | T12 | V18 | T7 |
  | V10 | T6（GT 三案；重啟由原生 `corridor-arming`、`corridor-superposition`） | V19 | T3、T4 |
  | V11 | T14 | V20 | 每個 production task 的完整回歸；T15 |
  | V21 | T9、T10 | V22 | T4 |
  | V23、V24 | T12A |  |  |

- H01～H09：T15。
- 本計畫列的是待執行工作；實際的 task、fix round、審查、hash、CI 與阻點記在 SDD `STATUS.md`，tracked 文件由 controller 依事實同步。
