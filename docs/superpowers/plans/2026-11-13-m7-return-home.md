# M7 正規回程實作計畫

> 執行使用 `superpowers:subagent-driven-development`。每個新 task 派一位新的 implementer；該 task 的 fix round 由原 implementer 修訂，再交獨立 reviewer 複審。核取框由 controller 依實際證據勾選。

**目標（Goal）**　合法 COMPLETE 投影 B 的參與者走固定回家門，先回 B，再經 B 的膜以原座標回 A。旅程終局可安全解除同艙占用。
**架構（Architecture）**　將既有 checked journal 擴充為能同存舊列與 HOME 列的單一權威。沿用走廊、回收、票額、原生移動與 chunk checkpoint，分別核對 Entry=B 與 Root=A。每 SID 的終局收據保留歷史，活躍列負責完成 B 的最後門狀態。
**技術基線（Tech Stack）**　Minecraft 1.21、Yarn 1.21+build.9、Fabric Loader 0.17.2、Fabric API 0.102.0+1.21、Loom 1.7.4、Java 21、Gradle 8.8、PowerShell 7。
**對應規格（Spec）**　[v1.6 遊玩條件組合裁示](../specs/2026-11-13-m7-return-home-design.md)，SHA-256 `E8AB80D3D7C1296CF64E00CEC16EE14AED30EED6AA06E35819794357DD68ECA2`。玩法、R1–R4 與授權出處見 [M7 實作紀錄](../../implementation-notes/2026-11-13-m7-return-home.md)。

## 2026-11-13 現行續行授權與止損

- 從 T2 依已審 plan 連續推進至 T8 已授自動化／整分支審查／docs；每 task C/I 清零且同 SHA required CI 真全綠才 closed，直接下一 task。T1 後「本輪不 T2」及 I11 單次處理限制均為歷史，已被本裁示取代；不重開 T1 或 spec／plan 審批。
- I2 是正式資料正確性義務，在 T2 由 HomeJournalBudget／正式 schema6／共用 writer 修復，附 fixed32 保租 root latch／COLLAPSING 具名 RED 與直接 production-owner mutation；不得延期或當超 M6 殘留。
- M6 同等限定驗證工具與證據做法；不豁免 binding 功能、strict schema／合法來源／預算／所有共用 writer、production RED/GREEN/mutation/focused/full/review/同 SHA CI。超標工具意見列殘留，不默認塞 T4。
- 每 task 同範圍記 N0、每整改 N1/N2…（Important 總數含新項）；任一連續兩整改輪窗口未下降即停報，不做下一輪。不得藉重命名、nonce、docs 或無證據重新分類洗數；Critical 永不帶過。
- 驗證工具依穩定 problem ID 記連續非預期失敗，同問題第三次即停，安全收回相關自有 owner 並保全原件；expected RED／negative／mutation 正確拒絕分列不算工具缺陷。production bug 與工具 bug 依證據分開；既有 Evidence3／NativeStartup3／main-only2 歷史原判保留，已移除框架不復活，不任意合併無關問題或拆簽章迴避。
- 每新 task fresh implementer＋一位獨立 task reviewer（spec＋quality 同席），fix 回原作者。controller `/root/m7_t2_onward` 是 note／AGENTS／plan 核取／progress／STATUS 唯一 writer。每 closed 短報 task／code pin／CI run／殘留／下一 task。
- 人工代操作開始（方式已選 Claude）、main ff-only、tag、PR／LICENSE、worktree 退役仍各自未授。正常 feature push 已授；既有 W10 producer 只核身分／hash／非reparse／owner／locks，不重建或重套 patch。保全部原 world／FAIL／UNKNOWN，修正用新 nonce/root。**2026-11-18 追加（AccessDenied）**：使用者 2026-11-18 09:14 第 2 題選「比照 M6，每個 code pin 一次（建議）」；適用範圍依同日 11:5x 第 4 題為 M7 剩下的 T5～T8。原文與 controller 執行說明見 [M7 note「最新：T4 CLOSED」](../../implementation-notes/2026-11-13-m7-return-home.md)與 AGENTS「M7 Windows atomic-move AccessDenied 單次重跑規則（使用者 2026-11-18）」。完整回歸唯一失敗是 Windows atomic move AccessDenied、沒有其他 FAIL，且 production 仍 fail-closed／退避（依 M6 原文補上的前提，controller 解讀）時，保留原 root，換新 nonce 重跑一次、不用再問；同一 code pin 第二次就停報；只改 docs 不重置次數（controller 執行說明）。本檔 Task 2（:134、:138）與 Task 3（:182）記的 AccessDenied 1/1 已用完、不刷新是當時的規則，保留為歷史，已被這條取代。（本段接在同一行，是為了不讓 Task 4 核取項的行號位移。）

以下 T1 單輪／不 T2 流程是歷史；本節已解除舊 hold，不變更已審玩法／資料／task 契約。原文見 M7 note 最上方同名節。

## 2026-11-13 T1收斂為M6同等（原同席C0/I0/M1後採用）

使用者原文見[M7 note「T1收斂、M6同等」](../../implementation-notes/2026-11-13-m7-return-home.md)及SDD/user-t1-m6-standard-ruling-20261113.md。取代上一輪PoC18/T2T3守門/退休流程；玩法不變、舊FAIL/根/計數不重置。

| 本輪範圍 | 契約 |
| --- | --- |
| T1 | 只保留兩平台JUnit（合法NBT大小上限/硬連結發佈）＋GameTest（實際入口守門/平台拒絕）＋M7 CI exact集合/正負例。完全取消T1 native PoC、measurement/shard/aggregate/default呼叫，不以skip/空矩陣/PASS chains=0代替。 |
| T2/T3與T4 | T2/T3不再跑T1 PoC。T4正式Windows39/78phase保持，依M6已驗probe做法薄接，不另造更嚴框架；無PoC退休提交/退休額外CI。舊Git/證據全留。 |
| Ubuntu | JUnit真volume硬link/大小與GT正式拒絕；不Linuxowner/native/main-only。原M6 Windows native/main-only jobs和所有舊required門檻照跑照保留。 |
| M6同等 | 固定baseline與逐行行為見SDD/t1-m6-equivalence-baseline.md/json；b26b90c/CI43373504422全success。PID+start/receipt hash/summary readonly+SelfTest照既有source；全class/argfile不可變/ZIP seal等超標要求列殘留不擋，也不默認轉T4。基本失敗根/XML/log保全仍是使用者要求，不得豁免。 |

### 本輪順序與停止點

1. 先本note原文及docs-only plan/spec勘誤，原唯一reviewer逐現OPEN12項（10舊I2/I4–I12＋F1/F2）分類並審C/I0。I1/I3舊ADDRESSED附註，原core/fix1判定不覆寫。分類用具體M6 source位置：保留M6內/超M6殘留不擋/移T2正式設計/nativePoC範圍移除；不可因「收斂」整批關閉。
2. 清零後原implementer只一輪scope-convergence：同步inventory/Gradle/testmod/gates/run-all/CI/oracle/README；T1不再import新native/main-only/consumer嚴框架，移除所有T1 native jobs/default執行/新startup日期門檻。可清掉未用tracked程式或保Git歷史，不刪ignored原root。不得改M6 source斷言/門檻/job。
3. 事前凍結一次窄T1 batch之code SHA、精確命令/expected、唯一root/nonce、預先具名negative。只執行JUnit＋GT＋真正CI接線正負例及M6等價summary readonly/SelfTest；不native單pair/18/39/新全class或argfile框架/額外main-only/clean/W10/full。source記codeSHA/原件hash即可，不延續上輪完整consumer快照門檻。本機沒有Ubuntu真環境則本機不假跑Ubuntu，推送後同SHA CI補真平台實證。
4. 一次定向任一非預期工具FAIL立即停、不修/重試/續跑/不push，安全收回已在途owned JVM、保原件；舊Evidence3/Native保守3/main-only2歷史不清。expected negatives必事前標明，正確拒絕不算工具故障。
5. 定向PASS後原同席只讀核差異/原件與新scope，保留M6內的C/I清零才正常push（已授權不另問），追同SHA新T1兩平台JUnit/GT及既有全部required jobs。超M6殘留不擋；不能把真入口/大小/硬link/CI負例/exact缺口稱殘留來豁免。CI FAIL保原判、不自動rerun；全綠才可關T1。
6. 這輪即使T1 closed也回root、不開T2。不新建/退役worktree，producer留存。只做必要本機candidate/docs commit，逐檔stage；每事件按實際更新note/AGENTS/ledger，CI終局先留工作區、下次合法docs提交收錄，不造無限CI。

### 現OPEN12項分類提案（須原席按M6 source確認）

- I2移T2正式HomeJournalBudget/共用writer：固定lease32 reserve0反證須由正式owner修/測，不能再以T1舊數字證上界。
- I4、I11及F1/F2涉及新T1真入口/當次JUnit-GT/CI正負/路徑/第一失敗即停的部分保留M6內；额外事件witness、全套raw byte封包等要求由原席對照來源判是否超標，不能自動關掉基本缺口。
- I5/I12與I6/I8/I9/I10的T1 native/main-only部分因scope移除；Windows T4原有39與既有M6 owner/hash/readonly/SelfTest契約保留，不自動攜入超M6 framework。I7全class/argfile/不可變DLI框架屬超M6殘留，不擋T1；不改碼/根/原件的使用者保全義務仍保留。
- I10的兩平台JAR隔離、I11的fresh XML/log/summary、自測、F1的輸出canonical路徑與F2的CI真正例/負例/立即停，依m6-ci-gametest/gates/ci-rule-check既有方式保持實際可用。舊source仍有的失效路徑須在本輪收斂後消失/修正，不以文件分類代替接線。

## 共通限制與證據

- 在 `.worktrees/m7-return-home` 的 `codex/m7-return-home` 執行。git 每條加 `-c safe.directory="C:/Users/Ben/Documents/minecraft QuantumChamber/.worktrees/m7-return-home" -C "C:/Users/Ben/Documents/minecraft QuantumChamber/.worktrees/m7-return-home"`。不要在 main 實作。
- task 啟動讀 AGENTS 現行入口、上述 spec／note、本 task、前一筆 ledger。臨時原件與 `progress.md` 放 `.superpowers/sdd/2026-11-13-m7-return-home/`。長期 gate 放 tracked `scripts/verification/`。舊 FAIL、root、receipt 保留。失敗記實際原因、暫停相依工作；修正後新 nonce，M6 重跑額度與 waiver 不自動沿用。
- 每次 commit、push、gate 終局由 controller 同步 note 與 AGENTS 入口。記 task、base/code pin、實跑命令／root／hash、退出碼、review range、遠端 SHA／CI attempt 與未決項。未發生事件寫「待驗」。同 SHA CI 終局先寫 ledger／工作區，下次文件提交收錄，勿為寫回該次 CI 觸發無限 CI。
- 每個 production task 都有具名 RED、GREEN、直接變異 production owner、還原原 bytes、focused、完整 run-all、獨立規格與品質審查、同 SHA CI。修正輪重新執行適用門檻。純測試／腳本／文件一席獨立 review、定向驗證與 CI，免 production mutation 與本機 full。T1依新M6同等只驗JUnit/GT/CI接線，不額外clean build或新main-only/native；既有兩平台封裝隔離與M6 main-only不變。
- 逐檔 stage 該 task 表列的變更與兩份 controller 狀態文件，先核 staged diff／清單。禁止 `git add -A`、覆寫既有 dirty、force push、force-add ignored 證據。先凍結本機候選 commit 再用其乾淨 code pin 跑 production full；若審查改碼，重新凍結／驗證。純進度文件另列 docs pin，遠端採最終推送的同 SHA CI。
- 一個 task 的 C/I 全清且 required CI 各 job 真 success 才 closed。依現行續行授權，T2 起閉合就直接進下一 task；人工代操作（方式 Claude）、main、tag、工作樹退役、PR、LICENSE 各自另問，無需為執行計畫追加整份核可。
- Root 僅 canonical `minecraft:overworld` 原 ORIGIN；Entry 僅 exact live catalog OVERWORLD COMPLETE PROJECTION。HOME door = `new DoorKey(sid, 1L, DoorKey.DoorWallSide.POSITIVE_LATERAL)`。SOURCE 與 legacy return-only 維持原意；FamilyCapabilityVersion=0，Nether／End 共用原版，M8 不排入。
- 啟動與選門各驗 A 的實際供電一次。選後 LOW 不取消，停用／拆除／結構失效停止旅行、保留選擇、checked 收尾才解除 A 保護及鎖。A 絕不重建、改門或清容器。新旅程須重新關 B 門，不必出艙，可沿用未到期藥效。7×7×7 與一格外殼不變。
- 相依順序 T1 → T2 → T3 → T4 → T5 → T6 → T7 → T8。T1–T6 的定向入口限既有 testmod，可呼叫 production owner，release 的 B activation guard 到 T7 才放行。不得用 production 開關、偽造 catalog 或跳過真 checkpoint 替代這個順序。（2026-11-18 v1.6：改為 T4 → T4A → T4B → T5 → T6 → T7 → T8，這是 controller 的排序，不是使用者裁示；新 task 與 T5～T8 追加項見檔尾「2026-11-18 v1.6 修訂」節。本段接在同一行，是為了不讓 Task 4 核取項的行號位移。）

### 常用命令與全程資料安全

- 現有定向 JUnit 入口：`pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M6JUnit -TestClass <類別全名> -Label <唯一英數連字標籤>`。每類各跑一次，核 XML 完整、零失敗／略過；舊 mode 名稱不代表 M7 集合已驗。
- 現有完整入口：`pwsh -NoProfile -File scripts/verification/run-all.ps1`。自然印出 `END ALL exit=0 HEAD=<本機候選>`、outer exit=0，逐一讀本輪 summary 原件。子 gate 的成功或 `-PreflightOnly` 不抵 full。
- **首次碰 W10 前**依 [驗證 README 的 W10 段](../../../scripts/verification/README.md) 重建指定 fresh detached producer `.worktrees/m6-w10-m5-producer`。核 tag object、peeled `a2d2b404329d2574469fca064a663e21fe89f333`、原 blob、patch、runner 與 diff 雜湊、唯一允許 dirty；已有資料先驗原件，不覆寫或重套。Windows console `chcp 65001`，讀回 65001。
- W10 入口含完整／preflight 的 run-all、m5-collapse-probe 未限 `-Only`、含 `w10` 或 `-PreflightOnly`，以及 m6-harness-safety-check 的 `ci-cwd-preflight`。先驗 canonical 絕對路徑、所有祖先非 reparse、沒有 live Java owner、session.lock 可獨占。世界只可唯一可恢復 move、逐檔 hash 還原。不能祕密清除舊 FAIL 世界來取得 fresh。
- T1 將建立下列入口，此前不存在。M7 GameTest 用 `gates.ps1 -Mode M7GameTest -Label <唯一標籤>`；`m7-ci-gametest.ps1 -Platform Windows|Ubuntu` 驗該平台 JUnit、GameTest XML、log、scope 與兩 JAR。T1沒有M7 native命令；T4另以Windows薄adapt接M6 owned/receipt/readonly/SelfTest模式，當期命令與39鏈到T4才啟用。均以 `pwsh -NoProfile -File scripts/verification/<腳本>` 呼叫。
- T1 在 `S/m7-inventory.json` 定義 Windows 與 Ubuntu 各自的 exact inventory，由 `portable` 加該 OS 專屬集合組成，runner、CI、summary 與負控驗實際 OS／集合。Windows 承擔需要 PlayerCheckpointStore 的正式成功入場、恢復、跨越與 playerdata 三窗口；Ubuntu 執行正式入口的非 Windows 原生玩家 checkpoint 拒絕，要求拒絕時幾何、玩家移動、active journal、鎖／票增量全為零。Ubuntu 不啟用 Windows 成功案例、兩平台皆不允許 skip 或用 testmod 繞過拒絕。tracker、真volume硬連結與可攜JUnit／GameTest兩平台實跑；M7原生checkpoint/獨立關門當機重開留T4 Windows，不是T1門檻。Ubuntu不寫Linuxowner、不跑native/main-only，Linux crash/reopen只由Windows推論，列已知限制。T1 先驗既有 A 平台界線，T5 與 T7 在各自正式 B owner／普通玩家入口重驗。下文「全集合／全部鏈」一律指該平台 manifest 的精確全集。
- 每個 task 只加入當次真的實作、非空的 JUnit／GameTest／native 集合。tracked 必要清單、source 宣告與實際 XML／manifest 三方相等；新案例註冊、fixture 變造反例、run-all 與雙平台 CI 同 commit 生效。舊 scope 各自精確匹配。禁止空集、skip、假 PASS 或把未實作鏈列為已啟用。
- 正常 push 指定 feature branch。用 `gh run list -R Ben513242/QuantumChamber --branch codex/m7-return-home --commit <sha>`、`gh run view <id> -R Ben513242/QuantumChamber --json headSha,status,conclusion,jobs` 核本 SHA 及各必要 step／job；保留 attempt／artifact digest。workflow 對應本機負例必須跑其實際 step 原文。

### 檔案責任圖

下文記號均能展開成唯一 repository-relative path。`P/`＝`src/main/java/dev/quantumchamber/`，`J/`＝`src/test/java/dev/quantumchamber/`，`G/`＝`src/testmod/java/dev/quantumchamber/gametest/`，`S/`＝`scripts/verification/`，`R/`＝`src/main/resources/assets/quantumchamber/`。大括號列出個別完整檔名。

| 責任 | 實際 owner／新增邊界 |
| --- | --- |
| 舊資料與新列共用持久權威 | `P/persistence/{SessionRecoveryState,SessionJournalStore,SessionRecoveryRecord}.java`；新 `JournalSession`／`HomeSessionRecord` 各自 strict，保持既有 candidate 讀者型別。 |
| 資源與端點身分 | `P/collapse/{CollapseAuthorities,ProjectionProtectionIndex,HomeEndpointAuthority,HomeRootTickets}.java`；`P/corridor/{CorridorPageManager,SlotAllocator}.java` 持有同一實例的全域預算。 |
| 終局或恢復 | `P/collapse/{HomeRootFence,HomeClosure,OriginDoors}.java`，`P/persistence/{HomeReceiptStore,ChunkSaveCheckpoint,SessionRecoveryManager}.java`。 |
| 啟動與走廊 | `P/superposition/{SuperpositionSessionManager,SuperpositionSession}.java`、`P/chamber/ChamberPowerCoordinator.java`、`P/corridor/{CorridorGeometry,CorridorPageManager}.java`。 |
| 膜、原生 transfer | `P/collapse/{HomePassage,PassageService,PassageTransferPolicy}.java` 與 `P/universe/{UniverseTransferService,HomeTransferResult}.java`。 |
| 入口、驗證及證據 | `build.gradle`、`.github/workflows/build.yml`、testmod entrypoints、`S/{gates,run-all,ci-rule-check,m7-ci-gametest,m7-home-probe}.ps1` 與 `S/m7-inventory.json`。每 task 更新有新增案例的清單／chain；`AGENTS.md` 與 M7 note 由 controller 維護。 |

### 五個獨立審查焦點

1. 合法大 cohort 靠近 16 MiB 時，其他 SID 的 candidate append 與 remap 的舊＋新 lease 同時發生。T1/T2 的 `legacyAppendCannotSpendUnselectedRemapAndCloseReserve` 驗原 mapping 與已承諾的終局空間。
2. A 暫載後相同 DoorKey 映射到另一 generation，或原玩家 entity 被替換。T5 的 `same_key_new_generation_or_player_never_selects` 驗 callback 只釋自己票。
3. registry 已落 disabled、journal stop 未落，重啟先嘗試 enable，DORMANT 沒有 B runtime。T4 的 `restart-enable-before-entry` 驗 opening fence 與 R1–R3。
4. B 原本普通關門、膜為 NONE，或 receipt 已發布但 active 移除失敗。T4 的 `close-ordinary-{cut}` 及 `receipt-existing` 鏈驗真實改門、重做 checkpoint、不覆寫與不早解鎖。
5. 傳送、Crossed 與 playerdata 各在不同提交點。T6 的 `move-before-crossed`、`crossed-before-player-save`、`move-and-save` 各用獨立 JVM 核真實登入位置與零重播。

### Task 1: M6同等的窄驗證入口

**新增／收斂** `J/persistence/{M7BudgetSpikeTest,M7PublishSpikeTest}.java`、`G/M7HomeSpikeGameTests.java`、`S/{m7-ci-gametest.ps1,m7-inventory.json}`。
**修改** `build.gradle`、testmod fabric.mod.json/filter/observer/preset、`S/{gates,run-all,ci-rule-check}.ps1`、`.github/workflows/build.yml`、`S/README.md`。移除T1 native/main-only/export/consumer框架的入口與相依；可刪未用tracked source，保所有Git歷史/ignored證據。production不動。
**消費／產出** 沿M6既有JUnit入口/GT Gradle run與gates exact oracle、m6-ci-gametest的fresh/raw/pace/JAR/readonly做法；產出M7兩平台各自非空JUnit/GT exact集合、原XML/log/hash/summary、真正workflow fixture正負證據。T1沒有native集合/成功收據，不執行native/readback/date/selftest腳本作影子門檻。

- [x] 只保合法NBT大小上限、same-bytes bounded讀取與硬連結no-clobber JUnit；I1/I3已處理回歸保留。移走形式上的所有後繼/CLOSE/固定lease預留公式證明，I2固定32反證列T2。startup/native publication日期工具不再是T1測項；兩平台真volume硬link/大小仍須真跑，不以假平台或skip代替。
- [x] GT用同一附著BE的ORIGIN成功/PROJECTION拒對照與既有正式A平台入口；Ubuntu拒絕/零新增副作用依M6既有做法，保源/實際XML exact、正常pacing/testmod隔離。不要用CLOSE欄位讀取冒充guard，也不為額外witness新改production。
- [x] T1 CI只JUnit/GT與M6同等封裝/summary，不新M7 native/main-only/measurement-shard-aggregate。M6原required build/windows-native/m6-native及原main-only/全部斷言不改。raw輸出放本輪安全新root，canonical/非reparse/已有root拒覆寫，原XML/log先保留/hash；不clean刪證據。
- [x] Java方法宣告/portable+windows或ubuntu清單/實際XML三方exact，所有required非空無failure/error/skip；移除native18與舊26/shard成功標籤，不用空列表PASS。JUnit/GT原件須本次呼叫、帶codeSHA與平台；verify-only/readback不可冒稱新runtime。
- [x] 照M6模式接真正workflow step fixture正例與drop/skip/wrong-scope等具名負例；每步即核預期exit/結果，首非預期立即停。F1路徑及F2正例/negative/停點依原席分類實際修掉或隨取消框架移除，不能只忽略error。
- [x] 本輪一輪整改後凍結一次窄batch，執行JUnit/GT/CI正負與M6等價readonly/SelfTest。不原生pair/18/39/完整consumer/main-only/clean/W10/full。FAIL即停不補修/重跑/不push；PASS後同席核新scope C/I0，正常push追同SHA雙平台新T1及全部既有required CI，CI FAIL無自動rerun。全success才T1 closed，仍不開T2。
- [x] controller按實際逐檔stage本task與狀態文件；超M6殘留列清楚不擋依據、不得影子阻擋或默認塞T4。保歷史原判/根/計數，回報來源分類/改檔/精確集合/實際一次命令rootSHAexit/CI/未知與新成本模型。

### Task 2: schema6 共同 journal 與不可變單 SID 歷史


**新增**　`P/persistence/{JournalSession,HomeSessionRecord,HomeJournalCodec,HomeJournalBudget,HomeReceiptStore}.java`、`J/persistence/{M7HomeJournalTest,M7HomeHistoryTest}.java`。

**修改**　`P/persistence/{SessionRecoveryRecord,SessionRecoveryState,SessionJournalStore,JournalNbt,SessionRecoveryManager}.java`、`P/corridor/SlotAllocator.java`、`J/persistence/{SessionJournalSchemaFiveTest,SessionRecoverySchema4Test}.java`、`S/{m7-inventory.json,gates.ps1,m7-ci-gametest.ps1}`、`README.md`。runner兩處原T1 JUnit硬編清單需最小同步／依受控inventory驅動，真執行T2新增兩suite並保T1既有4案，與source／XML exact同審（2026-11-13 routine ruling，功能scope不變）。依賴T1已驗大小上限/同volume發布與exact清單；正式預留設計/上界由本task負責，不沿用錯誤T1公式。

2026-11-13 routine擴檔：SlotAllocator只共用既有restore的shape/coverage/collision驗證，RecoveryManager只typed convergence/全列readback；舊兩類6=未知負例改7以配合正式升6，保全部其他舊strict斷言。source候選81bd13e7、五類focused118與M7 16/3已通過；full/review/CI未完成，未勾項仍待獨立審查/完整門檻。

整改第1輪（N0=5）：原席T2-I01～I05皆正式正確性，回原作者核實；必要最小擴檔含 `P/candidate/CandidateLedgerService.java`、`P/corridor/{CorridorPageManager,CorridorRepositionService}.java` 及具名資料／caller測試與exact inventory。不得改舊sameAuthority/occupies、不得以純容量pending吞真正IO/strict錯誤，不新增nativePoC或驗證框架。初候選full innerPASS/outerUNKNOWN受控終止，修後另新pin/full，未預勾最末閉合項。

2026-11-13 fix1實際測試接線：`G/M7HomeSpikeGameTests.java`新增Windows真caller容量案，`G/M2CorridorGameTests.java`僅walkNative package可見供重用既有native walk，新增 `src/testmod/java/dev/quantumchamber/persistence/M7CapacityFixture.java`；M7 exact集合21JUnit、Windows4GT／Ubuntu沿平台集合。source候選9d1e6ba已focused149與六owner mutation；先原席N1 C/I0，再修後完整full/CI，最後閉合項未勾。

2026-11-14 fix2僅State共同lease聯集合計＋既有JUnit兩上限/去重/checked後重試＋inventory，source f3a79ec。focused125/M7 23/4已核，先原唯一席N2，C/I0才full/CI；未預勾閉合。

2026-11-14 N2原席C0/I0/M1（N0=5→N1=1→N2=0），source f3a79ec；M02舊時態已同步。可接修後完整full/同SHA全CI，仍未closed，最末項未預勾。

2026-11-14授權單次重跑已自然ENDALL0＋actual ExitCode0（fullHEAD9bd/sourcef3，used1/1，summary7A40006A…），N2 C/I0；原FAIL保留。待正常push與同SHA5requiredCI真全綠，最後Controller閉合項仍未勾、T2未closed。

#### 2026-11-14 fix3：依真user新保存邊界修production

此段優先於root／原席先前「先驗save以上原鏈非reparse」推論；原文見note新巡檢節／SDD user-t2-ci-path-ruling-from-root-20261114.md。原N2=0歷史保留，CI新整合缺口I07待fix3，不能把舊scope審當新版清零。

- [x] 原同席窄確認spec§5.3／V01與本fix3清單忠實於user新方向C/I0，不重開其他玩法；之後原author做production fix3。
- [ ] 最小改 `P/persistence/HomeReceiptStore.java` 構造時save.toRealPath一次，只守save內data/receiptDir/leaf；必要正式caller受控IO路徑隨同小改，save以上junction/symlink/短名不拒、不檢查，內部reparse/containment/strict/exact/no-clobber全保。
- [ ] 具名Windows真GetShortPathName原始短名及ancestor junction成功publish/lookup，data junction拒；其他OS真實對應正負案例／exact集合，無M7skip假PASS；修 `J/persistence/{M7HomeHistoryTest,M7HomeJournalTest}.java` 正式save/data布局，新增最小必要具名path測試及 `S/m7-inventory.json`，不建FS/alias框架。
- [ ] rg其餘新production逐層祖先檢查同型並列窄處置；RED/直接owner mutation/bytes還原/必要focused，凍結新codepin、同席N3 C/I0後完整run-all、正常push新SHA首次全部required CI。原CI43540208676／所有FAIL不變，不rerun舊CI或只換docs重推。
- [ ] AccessDenied full單次額度1/1已用完，不因新pin重置；完整producer／UTF8／owner/locks前置及既有止損照舊，source正確性修正不是豁免安全或驗收門檻。

2026-11-14 fix3候選0a36323已Windows focused128/M7 26/4、真FS9/9與兩owner mutation；controller已核原件，原席N3已C0/I0/M1（I07已解，M03留診斷殘留）。非Windows真對應待新UbuntuCI，不預勾跨平台驗證或最末閉合項。

N3後source0a首次完整full已自然ENDALL0/actualExit0（HEAD5df/summaryDFAC895B…），新SHA首次CI仍待，T2閉合未勾；AccessDenied full額度1/1不可刷新，舊CI不rerun。（2026-11-18 起 AccessDenied 改用新規則，見本檔「2026-11-13 現行續行授權與止損」節；本段保留為歷史。）

**消費**　`SessionRecoveryRecord.Participant`、`SessionRecoveryRecord.SpaceLease`、`ChamberOriginAuthority`、`UniverseId`、`SessionRecoveryState.CommitResult/TerminalResult`。

**產出**　`sealed interface JournalSession` 共同提供 `UUID sessionUuid()/chamberUuid()`、`List<Participant> participants()`、`List<SpaceLease> spaceLeases()`、`SessionState state()`。舊 record 與新 `HomeSessionRecord` 實作；新列提供 `ChamberOriginAuthority rootAnchor()`、`HomeSessionRecord.EntryEndpoint entryEndpoint()`、`HomeSessionRecord.Home home()`。

**欄位型別**　`EntryEndpoint(UUID chamberUuid,UniverseId universeId,Identifier worldKey,DimensionRole role,BlockPos controllerPos,Direction facing,ChamberInstanceKind instanceKind)`；`Home` 中 Selection、CloseIntent 為各自有型別的分支，`HomeSessionRecord.CloseIntent` 的 NONE／CLOSE 與 Evidence 共用 §9.2 的驗證矩陣。

**跨 task API**　`SessionRecoveryState.allSessions()/allFlushedSessions(): Map<UUID,JournalSession>`、`admitHome(MinecraftServer,HomeSessionRecord): CommitResult`、`commitHomeRestore/commitHomeRollForward(MinecraftServer,HomeSessionRecord expected,HomeSessionRecord next): CommitResult`。歷史 `HomeReceiptStore.lookup(UUID): Optional<HomeSessionRecord>` 回傳經嚴格驗證、以外層 CLOSE 重建的凍結列；`publishOrVerify(HomeSessionRecord): void` 與 `requireAdmissible(UUID): void` 錯誤不可誤當 absent。


- [x] RED：`mixedRowsAndEmptyJournalKeepSix`、`legacyAppendCannotSpendUnselectedRemapAndCloseReserve`、`duplicateRawKeysAndHistoryMismatchFailClosed`；現行版拒合法 schema6／沒有 HOME 寫入路徑，先保存具名失敗。

- [x] schema1–5 留舊 exact 流程；schema6 envelope 僅 SchemaVersion/Records，無 RecordVersion 必恰舊12欄且有 context，有則必 int 2＋精確 §5.2 新列。新列 travel=1、semantics=LATERAL_BUFF_MAINTAINED、restore byte=0；root/entry 同 chamber、位置／facing 相同。讀寫全欄 types、enum、time 溢位、UUID、空 list held type、有限值／±0、1..25 人及快照不可變。不得混裝 legacy return-only；schema3 升版舊 Collapse 空；已升6即使清空仍為6。

- [x] 將 current／flushed、quarantine、pending、未知寫入收斂與 ownership 以同一資料源管理；舊型別 accessor 可提供相容檢視，全體讀者依 task 接線：本 task 接資料層玩家占用、reservation/collision、write/save/init；T3 接全域 busy；T4 接 startup fence；T5 接 startup space/recovery；T6 接 collapse。全數接妥前封住一般 activation。首次 checked ARMING 僅在既有 M5 instance authority 初始化且無未確認寫入。schema6 pending／readback 驗完整 wrapper、active 及 CLOSE。

- [x] 移入I2正式設計反證：`fixed_lease_reserve_covers_root_latch_and_collapsing`，以合法MEASURED+32 lease保留租約時寫ROOT_INVALID_STRUCTURE或進COLLAPSING，預留不可是0；同驗其他固定集合/共享舊append保HOME完成餘額。舊XML50397→50397/reserve0與原FAIL留歷史，須正式production owner修正及mutation證明，不靠T1範圍分類假關。

- [x] 由正式schema6與可達狀態證明公式計算 `HomeJournalBudget.requireReserved(NbtCompound wrapped): void`，以正式編碼及相同 tracker 核每個 writer 變更前的可容納性、成功後的 exact readback。舊 append、put、remap、upgrade、共享 writer 不得侵占；preselected phase 保 64、selected 按凍結集合，獨立最壞 receipt 也核。越界維持原 journal／mapping，不能因拒增長取消原隊伍。checked ARMING 前同時核 SID 的合法單檔上界與發布能力，拒絕不得改動既有 journal 或租約。

- [x] DONE 條件採 spec §9.1 單步狀態／進度矩陣與 ownership，§9.2 各原因的 state／Evidence／時序／DoorGoal 成對嚴驗；old sameAuthority／occupies 原義。恢復或未知的邊用 spec 指定 CAS，禁止跨 state 夾改核心身分、合併變更或 CLOSE 後續移動。

- [x] 使用 T1 發布機制，save canonical/非 reparse，按 lowercase SID 單檔精查；`DataVersion,data{SchemaVersion=1,SessionUuid,CloseIntent,Session}`，Session 僅內 CLOSE 正規化 NONE。active/receipt 同 SID 僅容許 exact 凍結 CLOSE。既存錯配／損壞保持原件；無能力即拒新 HOME，不掃目錄，失敗 temp 留證。

- [x] GREEN：所有舊 schema fixtures 及 25 人／64 slot 值、硬連結競爭、預算邊界、parse path 切換皆實跑；以基線 `2255027` 的真正舊 reader 或隔離 classpath 讀固定 schema6 bytes，須拒絕。README 說明首次 HOME 升6 後舊 build 不可降版；備份資料不能被測試改寫。

- [x] 變異 production：raw walker 漏 Home 內層、把 tracker 換 unlimited、未選只保現有 lease、選後漏 CLOSE、舊 append 跳預算、replace 既存 SID、空 journal 降版，各由上述正式 reader/writer 測試 killed 並逐檔還原。focused 跑兩個新 JUnit、SessionJournalSchemaFiveTest／SessionRecoverySchema3Test 與 M7 全集合。

- [x] Controller 同步並逐檔 stage T2 清單，本機候選 `feat: 支援有界 schema6 與不可變回程收據`。先依 README 重建／核 W10，再跑乾淨 pin 的完整 run-all；獨立規格／品質 C/I 清零、記 docs truth、正常 push 並核同 SHA CI 才 closed。


2026-11-14 T2 CLOSED：source0a/full5df/成功CI-docs935，CI43554024617 attempt1全部5required success；Win26/4、Ubuntu26/3與symlink真原件已核。fix3相關producer/owner/mutations/focused/full/newSHA首次CI均完成，原FAIL不改，M03交wholebranch。

### Task 3: 核對 B／A、占用與有界 A 票

**2026-11-14收尾交接（最新）**：真user「準備收尾交接」，本輪不fix2/runtime/full/push/T4。N1清零後full0e8於:test1164/2fail/2existingSkip自然1，GT未啟，兩JUnit待修／T3未closed；精確續作與原件見docs/handoffs/2026-11-14-m7-t3-handoff.md。handoff事實窄審最終docs C0/I0/M0不當N2，本機docs不push/CI並非豁免。下段為歷史。

**N1清零（2026-11-14）**：sourceaa1d354e／已驗7558b0e，N0=6→N1 C0/I0/M0，I01～I06/M01全ADDRESSED；原driverFAIL及全舊計數保。現進freshW10前置／固定pin完整full／新SHA首次五CI，尚未closed／T4。

**fix1候選（2026-11-14）**：sourceaa1d354e，六目標RED／GREEN9GT／九direct mutation livebytes還原已核；expiry原driverFAIL與semanticKILLED待N1分層保留，詳note。最後必要focused後同席N1，C/I0才full/CI，原fixture3/3不洗。

**N0終局／fix1（2026-11-14）**：C0/I6/M1（Important總6），原作者fix1處理正式I01～I06；report task-3-review.md與M7 note，FIX_BASE35e0f40。N1含新項總數，C/I0才full；原fixture3/3與再任一非預期即停不變。

**2026-11-14恢復裁示**：真user選「允許 N0 後續完整門檻（建議）」；原題/條件見M7 note與SDD user-t3-resume-ruling-20261114.md。從sourcea506既有證據freshN0，C/I0才完整full/新SHA首次五CI；保原fixture3/3、任何新同fixture非預期即停、AccessDenied1/1不刷新。下段STOP是歷史，不自動要求重跑已齊focused/mutations。（2026-11-18 起 AccessDenied 改用新規則，見本檔「2026-11-13 現行續行授權與止損」節；AccessDenied1/1 保留為歷史。）

**2026-11-14 STOP（未結案）**：同M7HomeAuthority／runGameTestM7 fixture三次非預期（665空A UUID／3ec初載範圍／6ae400tick卸載）3/3，依user止損＋root分組停報；sourcea5061383、定向HEADee2437e凍結，已在途996自然PASS不抵銷。N0/full/CI/push與下一task全部HOLD，僅只讀必要收尾／本機truthdocs；詳M7 note及SDD t3-fixture-stop.json，不自行恢復。


**新增**　`P/collapse/{HomeEndpointAuthority,HomeRootTickets}.java`、`J/corridor/M7HomeCoverageTest.java`、`G/M7HomeAuthorityGameTests.java`。

**修改**　`P/chamber/{ChamberCollapsePort,ChamberSessionGateway,ChamberSessions}.java`、`P/collapse/{CollapseAuthorities,ProjectionProtectionIndex,PassageTransferPolicy}.java`、`P/corridor/{CorridorPageManager,SlotAllocator}.java`、`P/superposition/SuperpositionSessionManager.java`、`src/testmod/resources/fabric.mod.json`、`S/m7-inventory.json`。

**執行接線補記（2026-11-14）**　新corridor JUnit／GT由受控inventory驅動正式runner／exact驗證，故gates.ps1、m7-ci-gametest.ps1、ci-rule-check.ps1同task最小同步；ChamberPowerCoordinator、SuperpositionSession、SessionRecoveryState及testmod原生票fixture按本task權威／占用／共用coverage契約必要接線，由同一task reviewer核。順序為RED/GREEN／mutation／focused齊→獨立C/I0→固定pin完整full→同SHA五required CI，全門檻不減。

**消費**　T2 全體 current/flushed 與 `HomeSessionRecord.EntryEndpoint`；既有 projection ledger、catalog、Universe lifecycle、registry、ChamberFrame、`PassageTransferPolicy.preloadChunks(ChamberFrame)`。

**產出**　`HomeEndpointAuthority.resolveEntry(ServerWorld,ChamberControllerBlockEntity): Optional<EntryEndpoint>`、`checkRoot(MinecraftServer,ChamberOriginAuthority,boolean requirePower): RootStatus`（READY／UNKNOWN／LOW／DISABLED／INVALID_STRUCTURE／DESTROYED／IDENTITY_MISMATCH）；另產出 `inspectEntry(MinecraftServer,EntryEndpoint): EntryStatus`，值為 VALID／UNKNOWN／ENTRY_AUTHORITY_INVALID／AUTHORITY_CORRUPT／AUTHORITY_UNREADABLE，供 T4/T6 區分缺載、拒絕、永久與可重試封存。

**所有權**　`SuperpositionSessionManager.globalChamberBusy(MinecraftServer,UUID): boolean`、`localPresence(ServerWorld,BlockPos): ChamberSessionGateway.Presence`；`claimProvisional(MinecraftServer,UUID chamber,UUID sid): boolean` 使用既有 sessions map 值分支。既有 A start 同查，不能讓本 SID upgrade 被自己拒絕。

**票 API**　`HomeRootTickets.acquire(MinecraftServer,UUID,ChamberOriginAuthority,Purpose): Optional<Lease>`；`Purpose` 僅 START_CHECK／SELECT_CHECK／HOME_PREPARE_PASSAGE，`Lease.full(): boolean`、`close(): void` 在 server thread。T4–T7 只透過此 owner 借票。provisional、DORMANT、READY、CLOSE 無走廊 Space 時亦須序列同 SID。將既有 CorridorPageManager.exclusiveOperation 的 operation owner 擴充為同一 server instance＋SID guard，有 Space 仍守原重入檢查。


- [ ] RED：`only_exact_complete_projection_resolves`、`provisional_wins_before_first_ticket`、`sameXZDifferentWorldConsumesCoverage`；先錄現行 inert 成例不能辨識或舊 accounting 漏計的具名結果。

- [ ] 查 B block/BE/facing/live instance、唯一 COMPLETE exact site（含 chamber、U、OVERWORLD）、catalog EAGER_ENABLED descriptor 同 live、根 registry exact A；只用現行 projections port 加窄介面，chamber 套件維持既有依賴 guard。PENDING／foreign／假 UUID／錯 U／frame／遺失或退化／未確認全部拒絕。B BE UUID 可 null，完全無 registerOrigin。

- [ ] A 與 B/B 共用 server-thread 非重入 claim；查 provisional、current、flushed、quarantine、未確認刪除、DORMANT／SEALED／CLOSE。舊 start 亦經同查。provisional 作廢先 invalidate callback、撤票，確認無 ARMING／reservation 殘留才解除。journal unreadable 保守拒絕；歷史不重建鎖。

- [ ] root ticket coverage 是 preloadChunks 與 Controller 水平 ±3 聯集，exact world＋chunk；每 SID 1 份 ≤4 refs，server ≤64 份／256 refs 並納入既有 4096 coverage。map 內不同 SID 負責自己的 ref，重疊不可錯釋。走廊 reserve/restore 同時看 root。

- [ ] 使用非建立 FULL 查詢，不在 server thread 同步等 chunk；START/SELECT 各 200 ticks，PREPARE 第 200 tick 仍未知釋票、200→12000 backoff、原 SID 續行。READY ticket 只限原期限。release 部分成功、例外、取消、late callback、reload、SEALED、stop 與 SERVER_STOPPING 均冪等，journal 卡住亦可釋 process 資源。

- [ ] GREEN：測 1/4/64/256/4096 邊界、A與走廊相同 XZ、兩 SID 同 chunk、mock 部分 acquire 拋錯後真票計數歸零、201 tick 才 FULL；`a_and_two_b_entries_contend_once`（A/B 與 B/B 重入）、DORMANT／SEALED／ARMING 未知擋 start。尚不讓普通玩家操作 B。

- [ ] 變異 COMPLETE→PENDING、略過 live instance、先加票再 claim、world 從 coverage key 移除、取消 leak；測試逐一 killed／還原。focused 跑新 JUnit／M7 GameTest 與原 ChamberCollapseDependencyGuardTest、ProjectionProtectionIndexTest。

- [ ] Controller 同步、逐檔 stage T3 清單、候選 `feat: 核對回程兩端並共用艙占用與票額`。核 W10、完整 run-all、獨立規格／品質 C/I 清零；push／同 SHA CI 成功才 closed。

### Task 4: root fence、checked CLOSE、B 門交接與重啟


**新增**　`P/collapse/{HomeRootFence,HomeClosure}.java`、`J/persistence/M7CloseMatrixTest.java`、`G/{M7HomeClosureGameTests,M7HomeClosurePhases,M7HomeProbe}.java`、`G/mixin/M7HomeCloseWindowMixin.java`、`S/m7-home-probe.ps1`。（2026-11-17 更正：`G/M7HomeProbe.java` 與 `S/m7-home-probe.ps1` 原列在「修改」；兩者在 T1 收斂 `04d42f4` 刪除，T4 Phase B1 `aa12ace`、`8c7c08f` 重新新增。）

**修改**　`P/QuantumSuperpositionMod.java`、`P/chamber/{ChamberLifecycleService,ChamberRegistry,ChamberRegistryState,ChamberProtectionService,ChamberMaintenanceInteraction,ChamberCollapsePort}.java`、`P/collapse/{OriginDoors,HomeEndpointAuthority}.java`、`P/persistence/SessionRecoveryState.java`、`P/superposition/SuperpositionSessionManager.java`、`src/testmod/resources/{fabric.mod.json,quantumchamber-test.mixins.json}`、`S/m7-inventory.json`。

**擴檔（2026-11-17，Phase A 實際改動，controller 補列）**　上列以外另改：
- `P/persistence/SessionRecoveryManager.java`：HOME roll-forward 的唯一重試寫出者（Phase A 審查 I-1）。
- `P/chamber/ChamberSessionGateway.java`：只補 `Presence.BUSY` 的 Javadoc。
- `G/M7HomeAuthorityGameTests.java`（T3 fixture），共三次改動，授權來源各不相同：
  - `550f12e`（Phase A 首輪，依連續授權，不是使用者裁示）：
    - CLOSE 改由 T4 owner `HomeClosure.step` mint；
    - 非停止分支從 PARTICIPANT_CLOSED 改成真到期的 EXPIRED；
    - 新增「結案列不能由外部 caller 自宣完成」的斷言；
    - 兩趟改用 continuation 串接。

    這次改寫讓第二趟在第一趟的收尾回呼裡同步啟動，引入了 fastutil rehash 重跑。
  - `bd84b8f`：第二趟的輪詢改為逐 tick 排程，依使用者第 1 題授權的「一次有界調查＋修正」。
  - `62beae7`：開頭呼叫 `M7HomeClosureGameTests.requireCandidateStores`。這是 fix1 回歸途中發現的既有順序相依修正（新增 batch 後執行順序改變），依連續授權，不屬第 1 題授權。
- 新增 `G/M7HomeFenceStartupProbe.java`：只在 M7 GameTest run 註冊的探針（審查 M5）。
  - 在 `SERVER_STARTED` 事件裡、`HomeRootFence` 開服掃描所在的預設 phase 之前，用同一個 port 記錄一個不存在的艙能否 enable。
  - 由 `fence_rejects_enable_before_startup_scan` 斷言被拒。

上列中 Phase A 未改的檔（`ChamberRegistryState`、`HomeEndpointAuthority`、`M7HomeProbe`、`M7HomeClosurePhases`、`M7HomeCloseWindowMixin`、`quantumchamber-test.mixins.json`、`m7-home-probe.ps1`）留給 Phase B 或依需要再改。Phase A／B 的切分見 M7 note。Phase B／P1／P2 的實際擴檔見本 Task 末尾「擴檔（2026-11-17～18，Phase B／P1／P2…）」段；那段放在核取項之後，讓核取項的行號不位移（程式 Javadoc 與 SDD 報告引用了這些行號）。

**消費**　T2 的 `commitHomeRollForward/commitHomeRestore`、`HomeReceiptStore`、T3 exact Entry／global busy／票與既有 `ChamberDoorService`、`ChunkSaveCheckpoint`。

**產出**　`HomeRootFence.bootstrap(MinecraftServer): void`、`onRootEvent(MinecraftServer,ChamberOriginAuthority,RootStatus,long): boolean`（true 限 stop 已確認或沒有需 latch 的旅程）、`permitsEnable(MinecraftServer,UUID): boolean`。透過 chamber port 安裝，不直接反向依賴 collapse。

**交接**　`HomeClosure.step(MinecraftServer,HomeSessionRecord): void` 收斂已凍結 CLOSE，或由當下已核全跨／expiry／持久 root latch 決定原因。正式互動入口 `HomeClosure.onParticipantClose(MinecraftServer,HomeSessionRecord,ServerPlayerEntity actor,HomeClosure.DoorPhase phase,long observedAt): ChamberCollapsePort.DoorUse`，phase=PREPARE／PASSAGE；`HomeClosure.onEntryStopped(MinecraftServer,HomeSessionRecord,ServerWorld entry,HomeClosure.EntrySignal signal,long observedAt): void`，signal=LOW／DISABLED／INVALID（DISABLED 不可達、一律拒絕，見 spec「T4 ENTRY_STOPPED DISABLED 勘誤」）。在事件 guard 內核 actor、cohort、phase、exact B、當時計時與真實 signal 再 mint Evidence；無事件的 step 不補造 actor 或時間。RESTART_CLOSED 只由 startup owner 持當次 instance UUID 與 startup READY 集合送出，不能由一般 tick 假造。journal 新 `finishHomeClose(MinecraftServer,HomeSessionRecord,HomeClosureProof): TerminalResult` 的 proof 為本 instance／該 SID／該列／B門及 checkpoint／exact receipt 的一次性權威，由 close owner 驗證，不讓外部 caller 自宣已完成。proof 型別放 `HomeClosure` 的巢狀 `HomeClosureProof`。


**Windows native固定矩陣（T4的權威來源，不依賴已取消/可清除的T1 source）** `close-{ordinary|sealed|passable}-{cut}`；十三cut逐字為 `before-close,after-close,before-door,after-door,before-checkpoint,after-checkpoint,after-temp-force,before-publish,after-publish,after-readback,after-recheck,before-remove,after-remove`。三門態×十三cut=39列；每列唯一nonce/root/save，依序crash（預定halt77）→新獨立JVM reopen（正常stop0），保留實際原件。以M6 manifest/receipt/readonly+SelfTest做法精確比對此列表/phase/退出，不以單純總數39或改名窗口替代。這是原已採固定矩陣的移置，不新增高於M6的框架要求。

- [ ] RED：`ordinary_closed_door_needs_native_checkpoint` 在舊膜 cleanup 遇 NONE 會留下普通關門；`restart-enable-before-entry` 的首個 maintenance call 不應跳過尚未落盤的 stop；`permanent_seal_cannot_be_archived` 拒偽造 evidence。（T4 結案：`ordinary_closed_door_needs_native_checkpoint` 有具名 RED／GREEN；`permanent_seal_cannot_be_archived` 的 RED 不成立（T2 的 `HomeSessionRecord` 已拒絕，現行 production 原件 PASS），改以 JUnit `permanentSealCannotBeArchived` 守門加 Phase A M4 mutation；`restart-enable-before-entry` 的同 JVM 部分在 Phase A `root_disable_latches_before_ack_and_reenable` 有 RED／GREEN，跨 JVM 部分以 B2a 原生列加 rm1、rm2 mutation 證明，不是在舊 production 上取得的 RED，見 M7 note）

- [ ] 開服 strict journal＋registry／ownership 完成後、任何 maintenance enable／entry 操作前掃 active selected（含無 runtime 的 DORMANT），不掃 receipt。registry confirmed disabled/destroyed/exact 撤銷 → per-root fence，逐 SID first-wins event。已確定根停用再重啟先 enable 仍 pending；UNKNOWN 不 mint ROOT。初始化失敗維持阻擋。（T4 結案：開服掃描、含 DORMANT（fix1 M6、B2a rm1）、disabled 的重啟先 enable 仍 pending（B2a 原生主鏈）、初始化失敗（fix1 M17）都有具名證據；缺具名證據的是「UNKNOWN 不 mint ROOT」（只有 `HomeRootFence.java:116`；Phase A 審查只概括寫開服 fence 核實，沒有點名這個分支）與開服掃描遇 destroyed、exact 撤銷的分支，見 M7 note）

- [ ] `setEnabled`、`setOriginEnabled`、`completeRemoval`／真正移除的持久提交點（含原生 setter）與結構觀測都通知同服務。註冊順序保 journal／M5 ready；普通 LOW 不發通知。registry 已落、stop 未落不能回報成功／允許復啟；同 tick disable→enable 仍先 checked latch。選後全階段可同 state latch，包含無 B runtime／部分返還。A 保護自 B provisional 起到 checked 終局；正常拆 A 拒，但管理員停用仍可。（T4 結案：持久提交點（含原生 setter）的通知、同 tick 停用→啟用、journal 未收斂時排隊、registry 已落而 stop 未落不回報成功、A 保護都已完成；「結構觀測」的通知沒有 production 呼叫端（`checkRoot`、`onRootEvent(INVALID_STRUCTURE/IDENTITY_MISMATCH)`），依 Phase A 審查 M6 交 T5／T6，見 M7 note）

- [ ] 新事件優先序：未確定 move／永久 TRR → pending journal 收斂 → 既有 CLOSE → root latch／queue → 普通終局。TRR、ENTRY_AUTHORITY_INVALID、AUTHORITY_CORRUPT 不可歸檔；未返完／有 lease 時停止旅行、保留 pending 給 T5 的返 B／清租約，不提前 CLOSE。普通缺載 B 保持 pending，不改 A。（T4 結案：優先序與不可歸檔原因已在 `HomeClosure.decide` 與事件入口實作、JUnit 覆蓋，「未返完」依本項只做到不提前 CLOSE；「普通缺載 B 保持 pending」在 T4 以測試票保持 B 的區塊（B1 假設 (c)），B1 審查要求 T5 有正式 B 來源票後，以真票確認重開時 B 無人無票保持 pending，見 M7 note）

- [ ] 唯一 owner 依 §9.2 矩陣 mint 原因與 evidence：ALL_CROSSED、EXPIRED、PARTICIPANT_CLOSED（PREPARE/PASSAGE）、ENTRY_STOPPED（LOW/DISABLED/INVALID；DISABLED 不可達、一律拒絕，見 spec「T4 ENTRY_STOPPED DISABLED 勘誤」）、RESTART_CLOSED、四個 ROOT_*。要求 closed≥各原時間、actor 是本人、expiry 真到、來源 phase／observed exact。close latch 用 roll-forward，未確認不改門；checked 後列凍結。具名 `participantCloseKeepsActualActorAndPhase` 同一 READY 列分別由兩位參與者於獨立 fixture 操作，Evidence 各核原 actor／時間；無互動或錯 phase 不得由 step mint。加入非 startup 呼叫無法生成 RESTART_CLOSED。（T4 結案：其餘原因的 mint、`participantCloseKeepsActualActorAndPhase`、非 startup 不能生成 RESTART_CLOSED 都已完成（Phase A JUnit 具名 RED／GREEN、M3），DISABLED 依裁示一律拒絕；ENTRY_STOPPED 的 LOW／INVALID 正式 mint 路徑沒有呼叫端（B 端在 T6），目前沒有 GameTest 驅動與 mutation，交 T5／T6，見 M7 note）

- [x] 對 exact B，普通／sealed／passable 均實際套 DoorGoal，逐格驗門、所有 B 相關 chunks 原生 checkpoint，`publishOrVerify`、再驗 B 門＋checkpoint、checked remove（restore CAS）後放鎖。PARTICIPANT_CLOSED 防夾 CLOSE_IF_CLEAR_ELSE_OPEN，其餘 OPEN，不能以 ownerless membrane queue 代替。遇未知或錯配保原件與 busy；移除後不得修舊門。

- [ ] GREEN：正式 owner 的 `close-{ordinary|sealed|passable}-{cut}` 在Windows逐一以正式39列／兩phase（T1原生PoC已取消，不抵正式集合） 驗 §5.3；另跑 `receipt-existing`，另測 checkpoint unknown／跨檔不符／已存 target 異值／成功後玩家主動關門。逐 phase 核兩側門格、region、識別、active與歷史 hash、資源、零移動。經正式發布與刪活列完成 >4096 個互異 SID，仍可新 admission，舊單檔 exact 可讀，禁止全目錄掃描或虛增獨立歷史計數。（T4 結案：Windows 39 列／78 phase、`receipt-existing`、checkpoint 結果未知／跨檔不符／已存 target 異值／成功後玩家主動關門、>4096 都已完成；原生列的 B 區塊以測試票保持載入（B1 假設 (c)，正式 B 來源票到 T5 才有），B1 審查要求 T5 以真票重驗，見 M7 note）

- [x] T4 Windows正式39保持；native runner優先薄接固定M6 probe-common owned機制、PID+start、receipt hashes、readonly summary+SelfTest；沒有T1 PoC/退休額外提交或CI。超M6的全class/argfile/ZIP seal等標殘留不擋，不默認必做；如需提高標準先交使用者。功能契約仍由原39及正式owner斷言證明，既有M6標準不改。
- [x] 日期工具TODO：來源為使用者提供Claude pwsh7.7.0重現，原ParseExact object[]誤綁單format。若恢復此呼叫，format集合明確`[string[]]@(...)`（或依M6原解析做法，不新造框架）；具名正例3/6/9位小數秒均接受、錯格式拒絕，保實際原件。cast碼存在不能當三種都已驗；本T1不重演/改造日期工具。（2026-11-17 註記：T4 B2b-3 已 grep，`scripts/verification/` 沒有任何 `ParseExact`／`TryParseExact`，M7 runner 只用 `[DateTimeOffset]::Parse`、`ConvertFrom-Json -DateKind String` 與 cast；判定為未恢復此呼叫、不適用，未新增 3／6／9 位小數秒正例。這是 implementer 的結論，controller 採用，不是使用者裁示；核取框等 T4 完整回歸與 CI 通過後才勾。）（T4 結案：完整回歸 `run-all-5c0458b7…` 與同 SHA CI 44207705353 都已通過，依上述註記勾選，見 M7 note）

- [ ] `restart-enable-before-entry` 真跨 JVM 留 registry disabled 已存、stop 尚未落盤，startup 先 direct enable 再操作 B；另驗 DORMANT、同 tick 復啟、部分 Crossed、stop 已落後 A 修復均不復活，普通 LOW 無 latch。對已有 READY 無已確認 root 的 startup 僅 RESTART_CLOSED，不等待 A FULL。（T4 結案：跨 JVM 主鏈與 DORMANT、同 tick 復啟、部分 Crossed、stop 已落後 A 修復不復活、普通 LOW 無 latch、READY 無已確認 root 只走 RESTART_CLOSED 且不等 A FULL 都已完成（B2a）；「再操作 B」因 T4 沒有 B 端續行 owner，以 journal 的 MEASURED→COLLAPSING 提交邊代表，T5／T6 有正式 B 端續行後要以真實 B 端操作重跑（B2a-M3），見 M7 note）

- [x] 變異掃描僅有 runtime、略過 direct setter、close 前提省略 checkpoint、先刪 active 再發 receipt、漏核 existing exact、TRR 允許 ROOT close。focused 跑 M7CloseMatrixTest／M7 GameTest／上述全鏈與 SelfTest，確認每個 production mutation killed、還原。

- [ ] Controller 同步、逐檔 stage T4 清單、候選 `feat: 持久完成回程終局並重建停用防線`。核 W10、完整 run-all、獨立規格／品質 C/I 清零、push 並核同 SHA CI 才 closed。（T4 結案：沒有用這個候選 commit，改成 Phase A、B0～B2b-5、P1、P2 各段分開 commit；W10 由 run-all 的 w10-preflight 核對（兩次都 exit 0）、完整回歸（第一次 FAIL 後依使用者 2026-11-18 09:14 第 1 題裁示換 nonce 重跑）、各段審查 C/I 清零、push 與同 SHA CI 44207705353 都已完成，T4 已結案，見 M7 note）

**擴檔（2026-11-17～18，Phase B／P1／P2 實際改動，controller 補列）**　以 `git diff --name-status cc92b66..HEAD`（HEAD `e28784c`）與逐檔 `git log` 核對；該範圍內的 `AGENTS.md`、M7 note、本 plan 與 spec 是 docs commit `c74bf79` 的改動，不列。上方「新增」「修改」與 Phase A 擴檔以外，另有：
- production：
  - `P/persistence/ChunkSaveCheckpoint.java`：只改 Javadoc，寫明 journal 不在 checkpoint 判定之內（`864b0fb`，P2-M1）。
  - `P/persistence/HomeReceiptStore.java`：抽出純計算的 `receiptPath`，收據讀寫與收據 ERROR 共用（`a7772a6`，P2-M5 第 4 點）；Javadoc 寫明只按 SID 查詢、禁止列舉目錄（`3e2c8c7`，B2b2-M2）。
  - 上方清單已有的 `P/collapse/HomeClosure.java`（B0 `7acc564`）與 `P/persistence/SessionRecoveryState.java`（P1 `c9ef60f`、P2 `cea8d44`、B2b-1 `864b0fb`、B2b-2 `a7772a6`）也在本範圍內改過。
- JUnit：
  - 新增 `J/persistence/M7NativeSaveFailureTest.java`（P2 `dbbb0d4`，B2b-1、B2b-2 補案）、`J/persistence/M7HomeHistoryScaleTest.java`（>4096，B2b-2 `647a127`；B2b-3 拆段、B2b-4 strict 趟抽樣；B2b-5 `5bcfce4` 只改註解，`e28784c` 鎖定 86 個 strict 趟與各段首尾）。
  - 修改 `J/persistence/M7HomeHistoryTest.java`（P1 `6926e93`）、`J/persistence/SessionJournalSchemaFiveTest.java`（P2 `dbbb0d4`、B2b-2 `647a127`）、`J/persistence/{SessionRecoveryManagerTest,SessionRecoveryStateTest}.java`（P2 `dbbb0d4`）。原生 save 斷言改用 `checkedSave` 的對照見 M7 note 的 P2 段。
- testmod：
  - 新增 `G/M7HomeChainPhases.java`（B2a `fca6d31` 起）、`G/M7NativeSaveFault.java`（P2 `dbbb0d4`）、`G/mixin/M7HomeReceiptWindowMixin.java`（B2a Step 0 `c58c129` 自 `M7HomeCloseWindowMixin.java` 拆出）。
  - 修改 `G/M4CandidateRecoveryProbe.java`（P2 `dbbb0d4`、B2b-1 `a8755ce`；M4 `readback-fault` 的新預期，依使用者 17:1x 追加題）、`G/mixin/SessionJournalWindowFaultMixin.java`（P2 加 `@ModifyArg`）、`src/testmod/java/dev/quantumchamber/persistence/M7CapacityFixture.java`（B2b-1，`PRIOR_TEST_RESIDUE`）。
  - `G/M7HomeAuthorityGameTests.java`（T3 fixture）第四次改動：`27415b4` 只在 `until` 加 label（等待餘量記錄），上限 200 與斷言不變；依連續授權，不是使用者裁示。
- 驗證與 CI：
  - `build.gradle`：`m7HomeProbe` run（B1 `aa12ace`）、`test` 的 `testLogging`（B2b-3 `ebc723e`）。
  - `.github/workflows/build.yml`：新增 `m7-home-native`（四片 matrix）與 `m7-home-native-aggregate`（B2b-3 `436cb5d`），以及 runner 環境比對與 `try/catch`（B2b-4 `926425c`）；`m7-validation` 新增規模段的 3 個 step（B2b-5 `5bcfce4`，依使用者 2026-11-18 規模測試裁示）；既有 job 與既有 step 不變。
  - `S/gates.ps1`：:470 M7Runtime 總時限 180→600（`e652c23`，依使用者 11:0x 第 2 題）；新增 `-M7Tests`、`M7ScaleRuntime` 與 `M7ScaleTest`（B2b-5 `5bcfce4`）。
  - `S/m7-ci-gametest.ps1`：新增 `-Segment Main|Scale`，`--tests` 改由各段 exact 集合產生，兩段互斥、聯集等於原始碼宣告（B2b-5 `5bcfce4`）。
  - 上方清單已有的 `S/m7-inventory.json`：B2b-5 `5bcfce4` 升 schema 4，拆成 Main 48 與 Scale 11。
  - `S/run-all.ps1`：recovery 的 `readback-fault` 分支（P2 `dbbb0d4`）；新 step `m7-home-native` 與 B2b1-M4 的直接核對（B2b-3 `434c858`）；summary step 的 `m7HomeNative`（B2b-4 `636d3a5`）；新 step `m7-scale` 與 `m7HomeScale`（B2b-5 `5bcfce4`）。
  - `S/m4-recovery-probe.ps1`：M4 `readback-fault` 的新預期與 `stopSaveCalls`／`universeUnchanged`（P2 `dbbb0d4`、B2b-1 `a8755ce`）。
  - `S/README.md`：M7 home probe、B2a、>4096、run-all 與 CI 接線、規模測試獨立一段各節（B1 起各段，含 B2b-5 `5bcfce4`、`e28784c`）。
- 上方「修改」清單中，整個 T4 都沒有改的檔：`P/chamber/ChamberRegistryState.java`、`P/collapse/HomeEndpointAuthority.java`。

### Task 5: 從 B 入走廊、唯一 HOME 選擇與保留式返 B


**新增**　`P/collapse/HomeDoorInteraction.java`、`P/corridor/HomeDoorLayout.java`、`J/corridor/M7HomeDoorLayoutTest.java`、`G/{M7HomeCorridorGameTests,M7HomeCorridorPhases}.java`、`R/models/block/quantum_bulkhead_home.json`。（v1.6 追加見檔尾「2026-11-18 v1.6 修訂」節。）

**修改**　`P/superposition/{SuperpositionSessionManager,SuperpositionSession}.java`、`P/persistence/{SessionRecoveryManager,SessionRecoveryState,MeasuredWorldSaveCheckpoint}.java`、`P/corridor/{CorridorPageManager,CorridorGeometry,CorridorRepositionService,SessionEntranceDoorService}.java`、`J/chamber/MembraneStateTest.java`、`P/chamber/{QuantumBulkheadBlock,ChamberCollapsePort}.java`、`P/candidate/CandidateDoorInteraction.java`、`R/blockstates/quantum_bulkhead.json`、`G/M7HomeProbe.java`、`src/testmod/resources/fabric.mod.json`、`S/{m7-inventory.json,m7-home-probe.ps1}`。

**消費**　T2 `admitHome`／兩種 CAS、T3 `resolveEntry/checkRoot/claimProvisional/acquire`、T4 stop fence／CLOSE；`MappingRef(UUID sessionUuid,long instanceEpoch,int slotId)` 為既有 exact 物理 owner。

**產出**　`SuperpositionSessionManager.startHome(ServerWorld,ChamberControllerBlockEntity,List<UUID>): ChamberSessionGateway.StartResult`（僅 T7 掛正式啟動）；`HomeDoorLayout.key(UUID): DoorKey`、`HomeDoorInteraction.onUse(ServerWorld,BlockPos,ServerPlayerEntity): Optional<ActionResult>`；`SessionRecoveryState.finishHomeReturn(MinecraftServer,HomeSessionRecord): TerminalResult` 僅容許未選 RETURNING、全員已返 B、最後實體清理/checkpoint 已驗的受守護移除。

**交付界線**　testmod 明確以這些正式方法驅動閉合 route；正常玩家的 B 入口仍維持原 guard。選後清理結果保留真 HOME 列，供 T6 PREPARE。


- [ ] RED：`home_station_one_has_25_cells_in_four_orientations` 若沿原一般生成則多門；`same_key_new_generation_or_player_never_selects` 與 `cancel_or_restart_returns_to_b` 核舊邏輯不會成功服務合法 HOME／同 key stale。（T5 結案：三案都有具名 RED：`home_station_one_has_25_cells_in_four_orientations` 在 T5-1 RED（`M7HomeDoorLayoutTest` 6 案 5 FAIL，首案 `expected: <25> but was: <8950>`）；`same_key_new_generation_or_player_never_selects` 在 T5-4 RED `t5-4-red-pin-303080cd` 以 `HOME_NOT_SELECTED` 失敗（RED commit 的 stub，C1）；`cancel_or_restart_returns_to_b` 的取消部分在 T5-2 RED 以「HOME_START_REJECTED」失敗。不勾的原因：restart 部分不在這個 GameTest 內（同一個 server 不重啟），改由 T5-5 原生 corridor 族 10 列在 RED `e0cf1a3` 的 reopen 以 `reservationRestoredAtStart` 具名失敗證明，見 M7 note）

- [ ] server thread 核 B 完整、FULL 供電鄰域、即時 ON、封艙、cohort／QuantumState、exact 來源；取得 provisional 再借 A START_CHECK；當次成功後在同 owner 重驗 B、全 cohort、原人／門；此時凍結快照、租走廊、checked ARMING。未確認不得建幾何／動玩家。unknown 寫入進既有 abort/quarantine 收斂，不能因 REJECTED 放行另一端。（T5 結案：各子項都有具名 GameTest（T5-2 規格審查第 1 節逐項對照：`home_entry_commits_superposition_with_entry_b`、`start_check_released_on_reload_and_timeout`、`unchecked_home_arming_keeps_chamber_busy_until_converged` 等），變異 M3、M5 被殺；句末的 quarantine 收斂與寫出前 REJECTED 由 T5-5 補的 `home_arming_quarantined_keeps_lock_until_converged`、`home_arming_rejected_before_write_releases_at_once` 見證（觸發方式與檔尾 T5-2 交接的字面不同：前者以預先隔離走到同一個 quarantine 分支，後者以非 NBT 位元組走 `requireAdmissible` 的 IOException 分支）。不勾的原因：前半各前置條件（B 完整、FULL 供電鄰域、即時 ON、封艙、cohort／QuantumState、exact 來源）與 FULL 後同 owner 重驗的負向案例沒有逐項具名（T5-2 規格審查第 1 節只列正向案與讀碼對照），見 M7 note）

- [ ] 建構與 startup restore 的 space/source ticket、參與者快照、取消、JOIN 下一 tick、幾何 checkpoint 全使用 explicit Entry=B，舊 SessionRecoveryRecord.origin() 與 legacy path 不變。正式 startHome 在任何 claim／ticket／reservation／ARMING 前先呼叫與舊 A 相同的 PlayerCheckpointStore.unsupportedReason(server)，非 Windows 受控拒絕。Windows 保持既有入場順序：checked ARMING → 逐人 native move → 重驗位置與 cohort 效果 → 逐人 PlayerCheckpointStore.saveAndVerify → 重驗位置、exact B 與效果 → checked SUPERPOSITION → commitInitial 發布 mapping。`last_checkpoint_fails_after_native_moves` 在最後一人 checkpoint 前注入失敗，驗沒有發布 SUPERPOSITION 或 mapping，依 checked ARMING 進度安全回 exact B。Ubuntu 驗拒絕前後 player pose、幾何、票、鎖、active journal 完全一致；未選取消、牛奶／任一凍結者失效整組返 B、不退款。exact B 不可用保持托管，無 A/spawn 替代。（T5 結案：入場順序、unsupportedReason 的位置、`last_checkpoint_fails_after_native_moves`、未選取消與牛奶／Buff 失效整組返 B 在 T5-2 完成；startup restore 的 space、來源票、參與者快照、JOIN 與幾何 checkpoint 全用 Entry=B，由 T5-5 原生 corridor 族的 reopen 斷言見證（`reservationRestoredAtStart`、`bTicketFormal`、`participantLoginPose`、`checkpointOnce`、`neverInA` 等）。不勾的原因：(1)「Ubuntu 驗拒絕前後…完全一致」改以 Windows 上的 `CheckpointPlatformFault` 模擬驗證（`start_home_checkpoint_unavailable_has_no_side_effects`），Ubuntu 未採計（暫停雙平台驗證）；(2) 句末「exact B 不可用保持托管」在 startup 路徑（`SuperpositionSessionManager.java:682–687`）只有讀碼，live 托管由 `returning_waits_for_exact_b_without_fallback`、`home_release_waits_for_exact_b_without_error_flood` 支持（T5-5 規格審查 M-1），見 M7 note）

- [x] 幾何 builder、overlay、refreshCandidates、remap／頁面伸展與 interaction 同一 HOME mode。入口 station0 lateral overlay 25 格不碰；四朝向 station1 POSITIVE 側唯一完整 25 格 bulkhead，其他側格為牆。HOME 門新增布林 state `home_marker` 預設 false，單一既有材質的不同模型，舊膜／候選模型照常。修改 `MembraneStateTest` 的全狀態 oracle，舊資料無 marker 預設 false；每一可列舉 state 恰一 variant。關閉且 home_marker=true 取 HOME 模型，關閉 false 取舊 bulkhead；open＋NONE 仍 air，open＋膜仍原膜模型及 X/Z 旋轉（含 marker 的指令組合）。一般門不產生候選、entropy、ledger、機率或文字。（T5 結案勾選：T5-1 的 `M7HomeDoorLayoutTest`（四朝向 station1 POSITIVE 唯一 25 格）與 `MembraneStateTest` 全狀態 oracle（RED 22 案 5 FAIL，缺 `home_marker`；GREEN 22/22），marker 指回舊模型的變異被殺；T5-2 以真 Space 驗 overlay 50 格都是 AIR 且與 HOME 門 25 格零交集、HOME 不發布候選也不寫 ledger；T5-3 `home_remap_builds_no_second_home_door`（換頁同一 HOME mode）；T5-4 `home_corridor_walls_never_produce_candidates`（candidate-door、refresh 兩個變異被殺），fix1 在有真正選定的 commit 案加 entropy、discovery 與 M4 ledger 的前後比對（`HOME_SELECTION_CONSUMED_CANDIDATES`）。機率與文字：HOME 門不定位為候選（`candidateDoor`、`selectableDoors` 都是空的），沒有候選就沒有機率；X2 由 T5-2 規格審查第 1 節以 diff 核對沒有新增玩家可見文字（沒有 `sendMessage`／`Text.`）。client 端實際載入模型不在本行字面內，列 T8 人工 smoke（T5-1 審查 M-4），見 M7 note）

- [ ] 點門記原 SID/player entity/world、pos、原 MappingRef／generation；借 SELECT_CHECK。FULL 後回 server thread 進原 session exclusiveOperation，重抓原 25 格 owner／mapping、bbox 完整在唯一 mapping、可互動距離、玩家在線活著非旁觀未 removed、全凍結人 Buff／未 Returned、leases ready、current=flushed=SUPERPOSITION 未選、B 身分電位封艙與 A 當下身分結構 enabled／電位。stale／取消／reload／晚到只釋該票。（T5 結案：T5-4 本體與 fix1 的 `M7HomeSelectGameTests` 以具名案例涵蓋 stale、取消、reload、SELECT_CHECK 200 tick 逾時（`stale_select_requests_never_commit`、`cancelled_select_request_is_dropped_promptly`、`select_check_released_on_reload`）、換 generation 與換實體（`same_key_new_generation_or_player_never_selects`）、離線、離開 bbox、旁觀、死亡、建造中不受理、B 斷電與開門、A LOW 與 registry 停用（`root_low_after_full_never_selects`）；變異 key-only、uuid-resolve、cohort-buff、root-power、root-disabled、b-power、b-seal、bbox、timeout、build-mutex、no-release 被殺。不勾的原因：FULL 時「A 當下身分結構」中的身分與結構失效沒有具名案例（`M7HomeSelectGameTests` 的 22 案中沒有）。讀碼：FULL 重驗要求 `checkRoot(...)==READY`（`SuperpositionSessionManager.java:1000`），`HomeEndpointAuthority.java:87–105` 對 DESTROYED、IDENTITY_MISMATCH、INVALID_STRUCTURE 等都不回 READY，所以不會選定；但只有程式、沒有具名案例，比照 T4 :255 不勾（一席 docs 審查 M-4），見 M7 note）

- [ ] checked MEASURED＋HOME first-wins 後釋 SELECT_CHECK；不能改選門者、cohort、Root/Entry。已選後藥效失效不撤銷。依既有保留式流程回 B、記 Returned、按 checkpoint 清走廊／lease；MEASURED DORMANT 持鎖不占玩家，stop 有效時交 T4，不重新選門。未選 RETURNING 走無歷史 checked remove。（T5 結案：`home_select_commits_measured_and_returns_cohort_to_b`（checked MEASURED、釋 SELECT_CHECK，no-release 變異以 `SELECT_CHECK_NOT_RELEASED` 被殺；`MILK_REVOKED_SELECTION` 斷言選後藥效失效不撤銷）、`two_players_same_tick_select_once`（first-wins）、`selected_checkpoint_failure_keeps_selection_and_lock` 與 `retiring_old_home_door_never_selects_and_selection_cleans_all_leases`（按 checkpoint 清走廊／lease，範圍分兩案驗，檔尾 T5-4 結案段 (e)）、engine-selected 變異以 `MEASURED_NOT_DORMANT` 被殺、`root_disabled_during_measured_return_still_returns_to_b` 與 T5-5 原生 `corridor-measured-stopped`（stop 有效時交 T4）；末句由 T5-2 的 `finishHomeReturn` 與變異 M4 完成。不勾的原因：「不能改選門者、cohort、Root/Entry」在 T5 沒有逐項的具名案例；T2 的 JUnit `homeEdgesAndOwnershipShareDurableAuthority` 只驗 MEASURED→COLLAPSING 時改 `CommittedAtGameTime` 或 Returned 會被拒（讀碼，`M7HomeJournalTest.java:154–181`），見 M7 note）

- [ ] GREEN：四朝向 25∩入口25=0、真互動成功／換頁無第二扇；A 探索 SOURCE fast path 與舊 profile 仍可選。延遲中變更 mapping、death/spectator/replaced／離線／離開 bbox、cohort Buff 已到期但尚未 tick 取消，以及 A FULL 入隊後轉 LOW 各零 selection。在接近 16 MiB 的合法混合 journal 由正式 `SuperpositionSessionManager.tick→CorridorRepositionService.tick` 驅動 `formal_tick_capacity_pending_preserves_home_mapping`：換頁前追蹤 `allFlushedSessions()`、以 `JournalSession`／typed HOME 分派，舊路徑沿原 predicate。PageManager 與正式 reposition 將容量不足歸為可重試 pending，不送入舊例外轉 RETURNING；若已暫保留新 slot，撤回未發布的額外資源，保舊 mapping、原 SID、未變 Selection 及 close 空間，容量恢復後重試。`MeasuredWorldSaveCheckpoint.ready/save(MinecraftServer,HomeSessionRecord)` 共用與既有 overload 相同的原生 checkpoint，相關 chunks 僅 exact live B frame＋走廊 leases；A 不可入列。另在正式 remap 時讓舊候選 append 嘗試侵占新舊 lease 預留；拒絕者留下既有 mapping／SID／可用 CLOSE 餘額，已承諾 remap 可完成。兩人同 tick 只一個 exact HOME；A 停用前後／未選重啟／離線 JOIN 僅回 B。（T5 結案：四朝向 25∩入口 25=0（T5-1）；真互動成功與換頁無第二扇（T5-4 commit 案、T5-3 `home_remap_builds_no_second_home_door`）；A 探索 SOURCE fast path 與舊 profile（T5-4、T5-5 的 default 子集，最終完整 run-all default 166/166）；延遲中變更 mapping、death／spectator／replaced／離線／離開 bbox、cohort Buff 失效、A FULL 後轉 LOW 各零 selection（T5-4 本體與 fix1）；`formal_tick_capacity_pending_preserves_home_mapping` 與正式 remap 時舊候選 append 不能侵占預留（T5-3）；`MeasuredWorldSaveCheckpoint` 的 HOME overload 範圍（T5-2）；`two_players_same_tick_select_once`；離線 JOIN 只回 B（T5-2 `offline_participant_returns_to_b_after_join`）；未選重啟只回 B（T5-5 原生第 1～3 列 `convertedToReturning`、`returnedToB`、`neverInA`）。不勾的原因：(1)「接近 16 MiB 的合法混合 journal」照字面觸發不了容量拒絕，改以記憶體加大壓力列觸發防禦分支（C6，檔尾 T5-3 的追加），容量 pending 也只涵蓋 journal 預留；(2)「A 停用前」對未選定列不能 latch stop，改驗 registry 停用（檔尾 T5-4 結案段 (d)），見 M7 note）

- [x] 新 native chain `corridor-recovery` 各在 ARMING、SUPERPOSITION、選擇未確認、MEASURED、部分 returned、cleanup checkpoint 前後切 JVM。核原玩家快照／Returned／lease／選擇存續相符。參與者回 B 不能錯送 A。（T5 結案勾選：實作為 `m7-home-probe.ps1 -Family corridor` 的 10 列 `corridor-*`、20 phase（本行的鏈名 `corridor-recovery` 對應這一族，設計稿 7.1；T5-5 規格審查 M-4）。六個切點依序是第 1 列 ARMING、第 2 列 SUPERPOSITION、第 3、4 列選擇未確認（受理未寫、寫出未讀回）、第 5 列 MEASURED、第 6 列部分 returned、第 7、8 列 cleanup checkpoint 前後，另有第 9 列 COLLAPSING 與第 10 列 stop。快照、Returned、lease 與選擇存續由 `journalRowFromCrash`、`participantLoginPose`、`selectionKept`／`selectionFromDisk` 核對，不錯送 A 由 `neverInA`、`returnedToB` 核對；RED `e0cf1a3` 的 10 列 reopen 都以 `reservationRestoredAtStart` 具名失敗，最終 pin `eedf2fc` 的完整回歸原生 57 列 COMPLETE、CI 46173905988 corridor 片 PASS。T5-5 規格審查判定沒有縮小本行。覆蓋界線（走廊幾何從未落盤就 crash、磁碟上已是 RETURNING 的未選定列）見 M7 note）

- [ ] 變異 station1→0、refresh 走一般 resolver、只比 DoorKey／忽略原 entity、跳過 A 二次電位、將 Entry 回傳改 Root、返還給回原 Buff，各由具名 test killed／還原。focused 新 JUnit／M7 GameTest／corridor-recovery 及舊 MembraneStateTest（全部模型 variant）、M2/M4 對應 suite。（T5 結案：六項變異都由具名測試殺掉、逐位元還原：station1→0（T5-1）；refresh 走一般 resolver（T5-4 refresh，殺在回呼內的 `IllegalStateException: durable lease／來源權威不符`）；只比 DoorKey（T5-4 key-only，`STALE_GENERATION_SELECTED`）與忽略原 entity（T5-4 fix1 uuid-resolve，`REPLACED_PLAYER_SELECTED`）；跳過 A 二次電位（T5-4 root-power，`ROOT_LOW_SELECTED`）；Entry 回傳改 Root、返還給回原 Buff（T5-2 M1、M2）。觀察：refresh 的失敗訊息是回呼內的 `IllegalStateException`，不是設計稿預期的 marker `HOME_CANDIDATE_PUBLISHED`，但仍由具名案 `home_corridor_walls_never_produce_candidates` 殺掉（`M7HomeSelectGameTests.java:462–463` 的 docstring 寫明），不影響本行。不勾的原因：(1)「忽略原 entity」的字面變異 uuid-only（與 alive）是等價存活，殺手改為 uuid-resolve（T5-4 fix1 規格複審判定合格，檔尾 T5-4 結案段 (a)），屬改由別的方式證明；(2) focused 的舊 `MembraneStateTest` 與 M2／M4 suite 不在最終 production pin 的 focused 兩輪內（`MembraneStateTest` 在 T5-1 focused；M2／M4 在 T5-4、T5-5 的 default 子集各一輪；最終 `eedf2fc` 由完整回歸涵蓋：JUnit 1213、default 166/166、normal 13/13），見 M7 note）

- [ ] Controller 同步、逐檔 stage T5 清單、候選 `feat: 從投影進入單門走廊並可靠返還入口`。核 W10、完整 run-all、獨立規格／品質 C/I 清零、push 並核同 SHA CI 才 closed。（T5 結案：沒有用這個候選 commit，改成 T5-0～T5-5 各段分開 commit、逐檔 stage；T5-5 是 `05e6b1c..eedf2fc` 共 12 筆。W10 由完整回歸的 `w10-preflight`（兩次都 exit 0）與只讀身分核對（`W10_IDENTITY PASS`）核對；完整回歸第一次 `run-all-9126ed32…` 跨本機午夜 FAIL，原判保留，依使用者 2026-11-29 00:1x 裁示換 nonce 重跑 `run-all-a366fc3e…` 自然 `END ALL exit=0`；各段審查 C/I 清零；已 push；同 SHA CI 46173905988 的 Windows 各 job success（Ubuntu 未採計，暫停雙平台驗證）。T5 已結案，見 M7 note）

### Task 6: HOME 準備、B 膜與 canonical 原生傳送


**新增**　`P/collapse/HomePassage.java`、`P/universe/{CanonicalHomeTarget,CatalogUniverseTarget,HomeTransferResult}.java`、`J/universe/M7HomeTransferTest.java`、`G/{M7HomePassageGameTests,M7HomeTransferPhases}.java`、`G/mixin/M7HomeTransferWindowMixin.java`。（v1.6 追加見檔尾「2026-11-18 v1.6 修訂」節。）

**修改**　`P/collapse/{CollapseService,EntryWatch,PassageService,OriginDoors,PassageTransferPolicy,HomeClosure}.java`、`P/universe/UniverseTransferService.java`、`P/persistence/SessionRecoveryManager.java`、`G/M7HomeProbe.java`、`src/testmod/resources/{fabric.mod.json,quantumchamber-test.mixins.json}`、`S/{m7-inventory.json,m7-home-probe.ps1}`。（v1.6 修改追加 `R/lang/{zh_tw,en_us}.json`，見檔尾「2026-11-18 v1.6 修訂」節 Task 6 追加項。）

**消費**　checked HOME、T5 exact Entry/Returned/走廊清理、T3 `HOME_PREPARE_PASSAGE`、T4 root stop／close、原 `UniverseTransferService.NativeMove` 與 PassageTransferPolicy。

**產出**　`HomePassage.tick(MinecraftServer,HomeSessionRecord): void`；`UniverseTransferService.moveToHome(ServerPlayerEntity,CanonicalHomeTarget,TransferSafety): HomeTransferResult`。target 內有 exact startup/server、原 ORIGIN、live canonical World 與經核 exact Entry。舊 `moveToUniverse(ServerPlayerEntity,UniverseWorldDescriptor,TransferSafety): UniverseTransferResult` 內用 `CatalogUniverseTarget`，保持原介面與 non-null catalog receipt。


- [x] RED：`canonicalHomeNeverCreatesCatalogOrWritesRoot`、`failedNativeRollbackNeedsActualObservation`、`partial_crossing_preserves_deadline`。只靠既有 returnToSource／catalog route 無法滿足。（T6 結案勾選：三案都有具名 RED：前兩案在 T6-1 RED `1e914f2`（JUnit `M7HomeTransferTest` 5 案 5 FAIL；兩案各 6、11 項以「沒有丟出 IllegalArgumentException」或 RED stub 的 `UnsupportedOperationException` 失敗）；`partial_crossing_preserves_deadline` 在 T6-5 RED `32d941f` 以 `PARTIAL_CROSSING_NOT_MOVED` 失敗。RED 取在 RED commit 的 stub 上（C1 做法，比照 T5 :313）；最終 pin 的完整回歸 JUnit 1226、HomeDoor 23/23 都通過，見 M7 note）

- [ ] selected MEASURED→COLLAPSING（commit≥selectedAt），保原進度，再完成尚欠返 B／清 lease；所有人 Returned/空 lease 才 PREPARE。無 stop 時 DORMANT 沿原觸發／退避，不因新 instance 擅自開膜。PREPARE、READY 提交及每人跨越前各重驗 exact A 身分、enabled、結構、FULL；選後不查 A 電位作允許。UNKNOWN 只停跨、限 200 票、釋票退避，READY 原 expires 繼續。（T6 結案：MEASURED→COLLAPSING（commit≥selectedAt、保原進度）由 T6-2 `live_measured_commits_collapsing_after_select`（m7 被殺）；DORMANT 沿原觸發由 `dormant_resumes_only_on_b_entry_edge`（m1、m4），帶 stop 不提交由 `dormant_with_stop_never_commits`（m8），不因新 instance 擅自開膜由 JUnit `startupMeasuredWaitsForDormant`（m3），DORMANT 失敗退避由 T6-3 m2b；「才 PREPARE」由 T6-3 `prepare_waits_until_cleaned_then_ready_opens_b_passable`（t2）；FULL（t7）、結構（t10）、選後不查 A 電位（t1、T6-5 m4）、UNKNOWN 不寫 StopReason（t3）、限 200 票與釋票退避（t4～t6）都有具名殺手；每人跨越前的重驗由 T6-5 m4、m10，READY 原 expires 由 T6-5 的 reload 案見證。不勾的原因：(1) PREPARE／READY 時「exact A 身分」失效（IDENTITY_MISMATCH）與 DESTROYED 沒有具名案（T6-3 只有 t14 的 log 間接經過 IDENTITY_MISMATCH）；enabled 只有 X2 案、沒有 mutation（T6-3 品質 M-4：這個性質由 `HomeRootTickets` 的授權保證）；(2) 跨越時的 UNKNOWN 照 spec :259 只停跨、不釋票（T6-5 報告 :39、:73，規格審查判符合 spec），與本行「釋票退避」的字面不同，見 M7 note）

- [ ] B 的 PREPARE／SEALED 膜守實體防夾、非參與者可離開、即時供電與來源資格；checked READY 才讓 B 門 passable／比較器15，opened/expires 不可變、expires=opened+1200 且 long 無溢位。A 備妥不寫 A 門／容器／projection／FIRST_WRITE，四種 root 失效進 T4，不封成等待修復。（T6 結案：比較器值交 T7 :381；T6 以 `localPresence`＝PASSAGE 加門 passable 代證（設計稿 11.4，R5）。其餘：PREPARE 膜的防夾與非參與者可離開由 T6-3 `prepare_membrane_yields_to_doorway_entity_and_outsider` 與 T6-4 `home_b_check_wait_outsider_teleported_in_gets_open_door`（m6）；checked READY 才 passable 由 T6-3 `prepare_waits_until_cleaned_then_ready_opens_b_passable`；A 備妥不寫 A 由 `prepare_ignores_root_power_and_never_writes_a`（t13、t14）；四種 root 失效進 T4 由 `rootEvent`（t10）；B 斷電等待由 T6-4 `home_b_waiting_resumes_after_power_and_reentry`（m2）。另外沒有具名案的：opened／expires 的 long 溢位只有 `Math.addExact` 的讀碼，見 M7 note）

- [ ] transfer 在三階段沿 M5 PASSAGE safety（finite、FULL、高度／邊界，無碰撞／流體／地板／安全 Y）；膜四朝向只限 frozen cohort 非騎乘，以原 XYZ／yaw/pitch／velocity。共用 native move、逐欄 postcheck、rollback；以 `server.getOverworld()` 與 exact live root 取當次 target，無 fake UniverseId／descriptor。（T6 結案：API 由 T6-1 完成：原 XYZ／yaw／pitch／velocity、共用 native move、逐欄 postcheck（m2 拿掉 pitch，被 `homeMovedRequiresExactPostcheck` 殺）、rollback（m3）、live `server.getOverworld()`（m1 同 key 外來實例，`CANONICAL_FOREIGN_INSTANCE_ACCEPTED`）、不造 UniverseId／descriptor（`canonicalHomeNeverCreatesCatalogOrWritesRoot`、catalog 寫入 0 次）；四朝向與騎乘拒傳由 T6-5 m14、m9；跨越時當場重驗 exact live root 由 T6-5 `rootAllowsCrossing`（m10）。不勾的原因：(1)「三階段沿 M5 PASSAGE safety」的各項（finite、FULL、高度／邊界、碰撞／流體／地板／安全 Y）沒有逐項的 HOME 具名案：safety 沿用 M5 的 `PassageTransferPolicy.INSTANCE`，T6 只以跳躍、流體、腳下空的跨越案見證；(2) T6-1 m4「移動後不再核 overworld」是等價存活，推導前提「vanilla `getOverworld()` 等同 `getWorld(OVERWORLD)`」規格審查沒有以原始碼核實（T6-1 規格 M-2），見 M7 note）

- [ ] `HomeTransferResult` 四 outcome：REJECTED_BEFORE_MOVE 無 native/rollback；MOVED 有 exact target、native+postcheck 且無 rollback；FAILED_ROLLED_BACK 有失敗 move 與實際回 B pose；FAILED_RECOVERY_REQUIRED 保留已觀測證據、進永久 SEALED 恰一 RecoveryRequired。僅 off-thread 可省 raw source；非有限保 raw observation。TRR 不重送、不拉回，每 instance 管理員 ERROR 一次。（T6 結案：四 outcome 的不變式由 T6-1 `homeTransferResultEvidenceInvariants`（m6）；REJECTED_BEFORE_MOVE 無 native 由 `move_to_home_preflight_rejection_makes_no_native_move`（m5）；FAILED_ROLLED_BACK 由 `move_to_home_half_move_rolls_back_to_b`；FAILED_RECOVERY_REQUIRED 由 `move_to_home_rollback_impossible_keeps_actual_evidence` 與 T6-5 的 TRR（恰一 RecoveryRequired、進永久 SEALED；m7 TRR 重送以 `TRR_RESENT` 被殺）。不勾的原因：(1)「僅 off-thread 可省 raw source；非有限保 raw observation」沿用 `UniverseTransferResult`，只有讀碼（T6-1 規格審查）；(2)「每 instance 管理員 ERROR 一次」：T6-6 起 TRR 分成「進入 SEALED」與「寫入被拒」兩種字句，各一則（T6-6 D9；規格 M-4 建議結案 docs 寫明「各字句一則」），與字面「一次」不同，見 M7 note）

- [ ] MOVED→單步 roll-forward Crossed，確認後立即 savePlayerData。未確認先停其他 move／close，僅收斂，不用位置猜測。rolled back 者仍在 B，可在未過期原通道重試。在 T6 `OriginDoors`／`PassageService` 以事件中實際 ServerPlayerEntity、DoorPhase、觀測時間調 T4 `onParticipantClose`；EntryWatch 核實 B 的現場 signal 與時間調 `onEntryStopped`。全跨完／expiry 交 step；startup 只走 T4 專屬入口。（T6 結案：MOVED→Crossed→`savePlayerData` 由 T6-5 m1（`PLAYERDATA_SAVED_BEFORE_CROSSED`）與原生 transfer 第 1～3 列；Crossed 未確認先停由 T6-6 c8（`CROSSED_REJECTED_CONTINUED`，補 T6-5 m5 的殺手）；rolled back 留 B、不寫 Crossed、原期限內可重試由 `rolled_back_crossing_retries_and_unrecoverable_seals_trr_once`（m6）；`OriginDoors` 以事件中的 `ServerPlayerEntity`、DoorPhase 呼叫 `onParticipantClose`（T6-4，`OriginDoors.java:494`；兩個取消案的收據核 actor 與 Phase）；B 的 LOW／INVALID 呼叫 `onEntryStopped` 由 `ready_b_low_or_invalid_calls_entry_stopped`（m8）；全跨完與到期交 step（T6-5 partial 案自然 EXPIRED、T6-6 c11）；開服 READY 不推進由 T6-5 m2、m15（同 JVM）與原生第 1 列（T6-7a m2、m7）。不勾的原因：傳給 `onParticipantClose` 的觀測時間（`getOverworld().getTime()`）只有讀碼，沒有具名斷言值，見 M7 note）

- [ ] AUTHORITY_UNREADABLE 只在新 instance 重試一次；未曾 READY、無 stop、當次恢復可 restore 回 COLLAPSING；曾 READY 只能 RESTART_CLOSED 原 timing／Crossed。永久 authority／TRR 不能 close 或自動重試。無 B 或 unknown 權威保持保守，資源依 T3 釋放。（T6 結案：每 instance 只重試一次由 T6-6 u1（`UNREADABLE_RETRIED_TWICE`）與 fix1 f1（重試遇非 VALID 也用掉本 instance 的驗證，`UNREADABLE_REFUSED_RETRIED_SAME_INSTANCE`；照 spec :269「每instance一次驗證」，T6-6 規格 M-2）；未曾 READY、當次恢復可 restore 回 COLLAPSING 由 `unreadable_retries_once_per_instance_and_opened_never_reopens` 的第二趟；曾 READY 只走 RESTART_CLOSED 由 u2 與原生 transfer 第 4、5 列（T6-7a m3 由第 4 列 `noReopen` 殺）；永久 authority 不 close、不重試由 u3；無 B 或 unknown 權威保持保守由 D3（catalog `loadError` 時判 B 未載入而等待）；資源釋放由 u5（`SEALED_LIVE_RUNTIME_NOT_RELEASED`）與 fix1 補的前提斷言。不勾的原因：restore 條件中的「無 stop」在原件中沒有查到獨立的具名案（資料層拒絕帶 stop 的 restore，只有讀碼），見 M7 note）

- [ ] GREEN：真 player 跨越（含跳躍、流體、腳下空、A 門關），兩人一跨一留、騎乘／非參與者拒傳，前置拒絕零 move、半改後 rollback 正確與 rollback 不可能的真證；比較 A 內容／門／既有 B projection ledger、allocation、catalog、discovery hashes／count，所有 HOME A-write hooks=0。（T6 結案：真 player 跨越含跳躍、流體、腳下空（`home_crossing_jump_fluid_and_unsupported_feet`）、A 門關（`home_arrival_requires_player_reclose_at_a`）；兩人一跨一留、騎乘與非參與者拒傳（`two_players_one_crosses_one_stays_riding_and_outsiders_never_cross`，`RIDING_PARTICIPANT_TRANSFERRED`、`OUTSIDER_TRANSFERRED`）；前置拒絕零 move、半改後 rollback、rollback 不可能由 T6-1 三個直接呼叫 `moveToHome` 的 GameTest（m5 被殺）；A 內容／門與 B projection ledger、allocation、catalog、discovery 的比對由 `CROSSING_STORES_WRITTEN`、`CROSSING_WROTE_ROOT`。不勾的原因：「所有 HOME A-write hooks=0」只有 PREPARE 階段有 hook 計數（`HOME_PREPARE_FIRST_WRITE`：FIRST_WRITE 計數 0），跨越案改以 A 方塊／門／容器與各 store 的前後比對見證，沒有以 hook 計數為 0 的具名斷言，屬改由別的方式證明，見 M7 note）

- [x] 三個需要正式成功入場的 Windows native chain 各有 fresh save/journal及不同 JVM 登入：`move-before-crossed` 強制最後成功 playerdata 在 B，核 Crossed 未確認、依真檔登入；`crossed-before-player-save` 已確認 Crossed＋舊 B playerdata，重登仍可在 B 且不補傳；`move-and-save` 已確認兩者，重登 A。另驗 `ready-unreadable-restart`（期限前／後）、`late-full-prepare`（201 tick 遲到 FULL），每案零重播／延時。（T6 結案勾選：實作為 `m7-home-probe.ps1 -Family transfer` 的 7 列、14 phase（T6-7a）。前三列照本行列名，各有 fresh save／journal 與不同 JVM 登入：依真檔登入在 B、Crossed 空、不補傳、`RESTART_CLOSED`；登入仍在 B、Crossed 保留、不補傳；登入在 A 同 XYZ。本行的 `ready-unreadable-restart`（期限前／後）實作為第 4、5 列 `ready-unreadable-early`／`ready-unreadable-late`（都是 `RESTART_CLOSED`、保原 timing／Crossed、不重開；第 5 列期限已過也不以 EXPIRED 重開）；`late-full-prepare` 是第 6 列：擋第一張 A 準備票、200 tick 租期逾時進 HOME_CHECK_WAIT，reopen 同 SID 重取票後才 READY，opened 不早於重取、expires＝opened＋1200。零重播由 `M7_HOME_TRANSFER_REPLAY`／`neverReplayed`、零延時由 `M7_HOME_TRANSFER_TIMING`（第 6 列）與 `M7_HOME_TRANSFER_CROSSED`（Crossed 與 timing）核對。第 7 列 `b-reentry-after-enable` 是 T4 :270 的重跑（Q2 (b)）。族 RED 12 項 9 KILLED、3 個預期存活（理由見 M7 note）；最終 pin `ef9f885` 的完整回歸原生 64 列 COMPLETE、CI 46409488251 的 transfer 片 PASS。第 6 列不收尾（結束時仍 READY，A 準備票的釋放由停服見證；T6-7a D2，兩席判成立），見 M7 note）

- [x] 變異 canonical 換同 key 外來實例、選後查 A 電位、PREPARE 先開 B 膜、postcheck 減一欄、假 rollback 成功、先存 player 再 checked Crossed、startup 重開 READY。focused 跑新 JUnit／M7 GameTest／上述五鏈與 SelfTest；逐一 killed 並還原。（T6 結案勾選：七項變異都由具名測試殺掉、逐位元還原：canonical 換同 key 外來實例（T6-1 m1，`CANONICAL_FOREIGN_INSTANCE_ACCEPTED`）；選後查 A 電位（T6-3 t1，`HOME_READY_REQUIRES_ROOT_POWER`；跨越時 T6-5 m4）；PREPARE 先開 B 膜（T6-3 t2，`PREPARE_MEMBRANE_BEFORE_CLEANED`）；postcheck 減一欄（T6-1 m2 拿掉 pitch，`homeMovedRequiresExactPostcheck`）；假 rollback 成功（T6-1 m3，`failedNativeRollbackNeedsActualObservation`）；先存 player 再 checked Crossed（T6-5 m1 `PLAYERDATA_SAVED_BEFORE_CROSSED`；原生 T6-7a m1 `crossedChecked`）；startup 重開 READY（同 JVM：T6-5 m2 `STARTUP_READY_REOPENED`；跨 JVM：T6-7a m2、m7 由原生第 1 列 `neverReplayed` 殺）。focused：各片的新 JUnit 與 M7 各段兩輪；「上述五鏈與 SelfTest」是 T6-7a 的 `-Family transfer` GREEN 兩輪（247.5／250.2 秒；fix1 255.8／250.3）與 SelfTest 負控 103。T6-7a 的 pin 已含最終 production（`30c279b..ef9f885` 沒有 `src/main` 變更），同 pin 另跑 M7 五段與完整 JUnit 1226，見 M7 note）

- [ ] Controller 同步、逐檔 stage T6 清單、候選 `feat: 由入口量子膜原位返回 canonical 原艙`。核 W10、完整 run-all、獨立規格／品質 C/I 清零、push 並核同 SHA CI 才 closed。（T6 結案：沒有用這個候選 commit，改成 T6-1～T6-7a 各片分開 commit、逐檔 stage；`43a511f..ef9f885` 共 32 筆（T6-0、T6-7b 只寫 SDD）。W10 由只讀身分核對（`W10_IDENTITY PASS locks=1875 runtimeOwners=0`）與三次 run-all 的 `w10-preflight`（都 exit 0）核對；完整回歸前兩次 `run-all-84a7e536…`、`run-all-ca3121d4…` 因同 pin 兩次真實 AccessDenied FAIL，原判保留，依使用者 2026-11-30 兩次裁示在 2026-12-01 午夜後重跑 `run-all-dae1fcf8…`，自然 `END ALL exit=0`；各片審查 C/I 清零；已 push；同 SHA CI 46409488251 的 Windows 各 job success（Ubuntu 未採計，暫停雙平台驗證）。T6 已結案，見 M7 note）

### Task 7: 開放正常 B 操作、在地提示與端到端回歸


**新增**　`G/{M7HomeEntryGameTests,M7HomeEntryPhases}.java`、`J/chamber/M7HomeFeedbackTest.java`、`docs/manual-acceptance/2026-11-13-m7-manual-smoke.md`（先建未執行清單）。（v1.6 追加見檔尾「2026-11-18 v1.6 修訂」節。）

**修改**　`P/chamber/{ChamberPowerCoordinator,ChamberActivationService,ChamberControllerLoadSyncQueue,ChamberRedstoneService,ChamberControllerBlock,QuantumBulkheadBlock,WorldChamberDoorAdapter,ChamberProtectionService,ChamberSessionGateway}.java`、`P/collapse/{HomeDoorInteraction,HomePassage,HomeClosure,OriginDoors}.java`、`P/superposition/SuperpositionSessionManager.java`、`R/lang/{zh_tw,en_us}.json`、`G/M7HomeProbe.java`、`src/testmod/resources/fabric.mod.json`、`S/{m7-inventory.json,m7-home-probe.ps1,README.md}`、`G/{M5CollapseWindows,M5CollapseDormantChains,M5CollapseFixture,M5UniverseProjectionGameTests}.java`。

**消費**　T3 的 `globalChamberBusy/localPresence`、T4 startup fence、`onParticipantClose/onEntryStopped` 收當時真事件、T5 `startHome/onUse`、T6 `HomePassage.tick/moveToHome`。T1–T6 全部 closed，三項 spike 和正式 owner 證據可由清單讀回後才啟用。

**產出**　實際紅石／關門、載入同步、門互動、膜與 lifecycle 接通同一套正式 HOME 路徑；沿用現有呼叫端 contract。公開行為由 `formal_projection_trip_uses_real_controls` 與 `formal-home-trip` 鏈固定。


- [x] RED：現有正式入口 `formal_projection_trip_uses_real_controls` 在確認合法、完整供電 B 關門後仍 inert。記 A 舊探索正常作對照；禁止以直接呼叫 startHome 充當本案成功。（T7 結案勾選：T7-1 的乾淨 RED pin `595bad1`（root `t7-1-red2-a1fcb5eb`）以 `ENTRY_INERT`（comparator=0、provisional=null、evaluations=6）失敗，同一 root 的 A 舊探索對照通過；RED pin 的 production 只有 no-op stub（`refreshEntry`／`reconcileEntry` 一律 INVALID，與原本的 inert 等價），沒有以直接呼叫 `startHome` 充當成功；GREEN 起 B 由玩家親手關門、經真實協調器 START_CHECK。第一次乾淨 RED（`52fadfa`，`t7-1-red-b0851721`）以 `ENTRY_NOT_EVALUATED` 失敗，是觀察窗口太早（本案非預期失敗 1／3），`595bad1` 只修觀察窗口後重跑。本案 GameTest 的 B 是 HomeEntry 式 fixture，正式 A 旅程只在原生 `formal-home-trip`（設計審查 M-9）；最終 pin `c1bcd9b` 的完整回歸 EntryTrip 6/6，見 M7 note）

- [ ] 以 T3 checked COMPLETE route 取代 power coordinator 合格 B 的 inert 分支。無效／PENDING／role 錯留 comparator 0；B 開始檢查、進走廊、返 B、封存與 READY 各對 local owner。其他合法端 busy 11，B 等待／封存 11、READY 15。A 保護與 A 的比較器顯示 busy，但不能因 B presence 在 A 開關膜、A LOW 誤取消或讓普通玩家拆艙。（T7 結案：T7-1 以協調器 B 分支（`ChamberPowerCoordinator.refreshEntry`／`reconcileEntry`，只在投影索引內的 Controller 進入）取代 inert 分支，B 分支不呼叫 `reconcile`、registry、`setChamberUuid`（M7 `ENTRY_WROTE_ROOT_POWER`、M8 `UNVERIFIED_IDENTITY_WRITTEN`）；比較器對照表（UNKNOWN／BUSY 已核實 11、未核實 0，ARMING 7，ACTIVE、RETURNING／COLLAPSE 11，PASSAGE 有電 15，NONE 依記號、latch、預覽、activationBlocked 為 3）由 JUnit `M7EntryCoordinatorTest` 與 M4、M6、M9、M10、M12 見證；未核實、PENDING、錯 frame、原艙不在都是 0 由 `entry_unverified_projection_stays_inert`（M1 `UNVERIFIED_NOT_INERT`）；B 15、A 11 與 A 不用 B presence 由 `entry_comparator_follows_local_stage_and_a_stays_protected`（M2 `A_USES_B_PRESENCE`）；暫占期間 A 不能拆由 M3 `A_UNPROTECTED_DURING_STAGING`；READY 期間 A 斷電不誤取消見同案（T7-1 規格審查第 1 節）。不勾的原因：(1)「role 錯」只有讀碼（B 分支只在動態世界進入，其他情形走既有 INVALID，T7-1 規格審查第 1 節）；(2)「不能因 B presence 在 A 開關膜」在原件中沒有查到以 A 膜為對象的具名案（M2 以 A 比較器殺），見 M7 note）

- [ ] 貼近操作時機送 translatable keys，兩份 locale 同 key、無 UUID/schema/token。至少 `message.quantumchamber.m7.{root_unpowered,root_disabled,root_destroyed,root_invalid,checking_root,check_timeout,chamber_busy,return_stopped,transfer_failed}`、`title.quantumchamber.m7.home_arrived`。覆蓋「正在檢查原艙…」「原艙檢查逾時，請稍後重試」「這座艙已有旅程進行中」「已回到原本世界。」；停用/失效/未跨/回滾按實際結果。已到 A 者不再收到通道關閉 actionbar。（T7 結案：T7-2 新增純函式 `M7HomeFeedback` 與 23 個 key（T7-4 Step 0 再加 `message.quantumchamber.m7.select_failed`，T7 共 24 個，兩份 locale 同 key），本行列的 9 個 message key 與 `title.quantumchamber.m7.home_arrived` 都在；JUnit `M7HomeFeedbackTest` 7 案核兩份 locale 同 key、值不含 UUID／schema／token、四句 spec 原文逐字；送出時機與對象由 `entry_start_messages_follow_root_status`、`select_check_messages_follow_root_status_and_building_hint`、`door_close_tells_chamber_busy_only_when_other_end_busy`、`root_stop_sends_return_stopped_to_not_crossed`、`home_arrival_title_and_closed_notice_skip_arrived` 見證；mutation x1～x10、x8b 都 KILLED（例如 x2 `MESSAGE_LEAKS_UUID`、x5 回滾不送到達 title、x6 `RETURN_STOPPED_BEFORE_CHECKED`、x7 `CLOSED_NOTICE_TO_ARRIVED`）。不勾的原因：(1) 停服時 STAGING 的 cohort 也會收到「原艙檢查逾時，請稍後重試」，與「按實際結果」的字面不符（T7-2 規格 M-3、品質 M-3）；(2) A 結果 UNKNOWN 送 `check_timeout` 沒有見證（規格 M-1），選門的 DESTROYED 只靠與 START 共用對應（規格 M-2），見 M7 note）

- [ ] 整合 load-sync、regular redstone refresh、兩端門攔截、首次／startup recovery、player JOIN、reload 與 stop。原 root 事件停旅行並保持 A 保護至 checked 終局；成功後 B 普通開門，玩家實際重新關門才有新 SID。不得把 A 復啟、未到期 Buff、原玩家仍在 B 或 receipt 本身當新 start。（T7 結案：T7-3 的 in-process GameTest 涵蓋 load-sync（`entry_join_startup_and_stop_never_start_new_sid`：B Controller chunk 完全卸載再載入，新 BE 從 NBT 讀回 latch，`LATCH_NOT_PERSISTED`）、紅石刷新（各負向窗口都要求協調器再評估，`ENTRY_NOT_EVALUATED`）、兩端門攔截（formal 的 A 門親手開關、B 擁有期間非參與者被拒）、player JOIN（真 `ServerPlayConnectionEvents.JOIN`）、`/reload`（`formal_a_and_b_reload_independently`）；原 root 事件停旅行並保持 A 保護到 checked 終局（`root_stop_unlocks_only_after_checkpoint` 的 `UNLOCKED_BEFORE_CHECKPOINT`、`ROOT_LOCKED_AFTER_CHECKPOINT`）；玩家實際重新關門才有新 SID，A 復啟、未到期 Buff、原玩家仍在 B、receipt 本身都不當新 start（各窗口 `NEW_SID_WITHOUT_RECLOSE`、`RECLOSE_NOT_STARTED`；T7-3 r1b）。開服接手與停服由原生 `formal-home-trip`（T7-4）見證：`after-remove` halt → reopen 的 `evaluatedAfterAttach`、`noStartBeforeReclose`、`latchFromDiskWithoutClose`，親手開關一次才有新 SID，之後正常停服。不勾的原因：(1) 設計稿第 5 節 M-8 子情境（開服 attach 只有 HomeResume 的未選定列）沒有任何見證（T7-3 D-1，列入技術債表）；(2)「成功後 B 普通開門」：formal 與 root_stop 收尾後沒有先斷言 B 門是一般開門（T7-3 規格 M-2）；(3) load-sync 之後窗口內的評估沒有證明來自 load-sync 佇列（規格 M-5），見 M7 note）

- [ ] 舊 W4/W6 與 recognition oracle 在 T7 一起修：W4 的 PENDING／其他未證權威端顯示 0；W6 在 JOIN 前同艙舊列仍 busy、該 COMPLETE 端權威已核實則 11。recognition 案逐一核同艙已確認 COMPLETE 11、未核實／異身分投影 0。保留保護、無新 Origin、不能只靠載入／上電自啟動，使用 allSessions/allFlushedSessions 的 typed Entry 查無新 B session。保留所有舊 FAIL，不重定義 M5 歷史證據。（T7 結案：T7-1 改寫 M5 oracle：recognition 核同艙已確認 COMPLETE 11（前提 marker `M7_RECOGNITION_ENTRY_UNRESOLVED`）、異身分投影 0，加 typed 的 `noHomeSessionFromU`（走訪 `allSessions`／`allFlushedSessions` 的 `HomeSessionRecord.entryEndpoint`）；W4 照舊 inert，W4／W6 加 `noHomeSessionAtProjection`；W6 依 `resolveEntry` 二擇一；recognition 的 witness 鍵改名，舊 root 與 M5 note 原樣保留（T7-1 規格審查第 5 節）。T7-1 一次性門檻 `m5-collapse-probe.ps1 -Only w4,w6` PASS（W6 實跑走 `UNRESOLVED_INVALID_0`）；最終 pin 的完整回歸 M5 GameTest 60/60、`m5-collapse` 69 phase PASS。不勾的原因：(1) W6 只走 `UNRESOLVED_INVALID_0`，「該 COMPLETE 端權威已核實則 11」分支沒有實跑，二擇一也沒有釘在第一次實跑的分支（T7-1 規格 M-3、品質 M-3，依收斂裁示列入技術債表）；(2) typed Entry「查無新 B session」斷言在 testmod JVM 由鉤子結構性保證，沒有鑑別斷言（規格 M-2），見 M7 note）

- [ ] GREEN：Windows `formal-home-trip` 以正式 A 旅程產 B COMPLETE、B 正常啟動 → 唯一門 → 回 B → 膜 → A；核每個 SID／Root／Entry、兩端比較器、門、標題、實際 pose、A 舊內容，testmod 只能觀測／安排世界狀態。B re-entry 可由其他合法投影發起，不能建新 ORIGIN。（T7 結案：分工是 formal GameTest 與原生列各證一部分。formal GameTest `formal_projection_trip_uses_real_controls`（B 為 HomeEntry 式 fixture，T7-3 延伸到全程）核 SID／Entry／Root、兩端比較器（SUPERPOSITION B 11／A 11、READY B 15／A 11）、唯一門 `UNIQUE_HOME_DOOR`、回 B、膜、到達 title、A 同 XYZ（`ARRIVAL_POSE`）、A 舊內容（`ARRIVAL_WROTE_ROOT`），同一座 B 再入場不建新 ORIGIN（`REENTRY_NEW_ORIGIN`）。原生 `formal-home-trip`（T7-4 A）以正式 A 旅程產 B COMPLETE（親手關 A 門出發、原生互動選門、RESOLVE、PASSAGE_READY、`bComplete`），再 B 正常啟動 → 唯一 HOME 門 → 返還 → READY（B 15）→ 跨越（title）→ 收尾。站位／走動以傳送模擬（T7-4 A 兩席判定只安排世界狀態、推進全由正式程式，足以算正式 A 旅程）。不勾的原因：(1) 原生列沒有 exact 核 rootAnchor（由 P1 到 A 同 XYZ 間接證實），HOME 期間 A 比較器（應為 11）沒有記也沒有斷言（T7-4A 規格 M-1、品質 M-4）；(2) A 舊內容的比對基準取在 HOME READY，B 啟動到 READY 之間的 A 寫入看不到（規格 M-2）；(3)「可由其他合法投影發起」只做同一座 B 再入場（T7-3 規格 M-4），見 M7 note）

- [ ] `root_stop_unlocks_only_after_checkpoint` 標定 R1–R4：選後 A LOW 仍跨，A 停用／管理員拆除、已跨與未跨分留 A/B、舊 SID 另檔保留、解鎖後新 SID 未選、有效效果可沿用、過期須補。新 SID 仍須 start/select 檢查，無需先出艙。半返還與 receipt pending 維持 lock/保護。（T7 結案：`root_stop_unlocks_only_after_checkpoint`（T7-3）：[R1] 選後 A LOW 仍跨（`ROOT_LOW_STOPPED_TRIP`、`ROOT_LOW_BLOCKED_CROSSING`）；A 停用後收尾 checked 之前維持 busy、A 保護、沒有收據與新 SID（`UNLOCKED_BEFORE_CHECKPOINT`），checked 之後才解除（`ROOT_LOCKED_AFTER_CHECKPOINT`）；[R2] 收據 ROOT_DISABLED、Crossed 只有已跨者，已跨者在 A、未跨者在 B（`ROOT_STOP_SPLIT`），舊 SID 收據不變（`OLD_RECEIPT_CHANGED`）；[R4] 解鎖後新 SID 未選、cohort 只有未跨者、沿用未到期藥效、不先出艙（`NEW_SID_NOT_FRESH`），過期之後沒有新 SID、補喝才啟動（`REFILL_NOT_STARTED`）。本案在 RED pin 即通過（現況已成立，T7-3 D-2）。不勾的原因：(1)「A 停用／管理員拆除」只做停用，ROOT_DESTROYED 的回程收尾在 testmod 沒有案（T7-3 規格 M-3）；(2)「半返還」只以 CLOSE 凍結寫出待確認的窗口代表（T7-3 D-4），見 M7 note）

- [ ] `formal_a_and_b_reload_independently` 驗兩端 reload 後可開新 session；重疊 A check 取消與釋票、已 checked HOME 保留。重跑既有 M4 SOURCE、M5 catalog 路徑、M6 各 profile、同 U respawn、Nether／End shared、legacy return-only。供電、藥效與 cohort 限制沿 M2/M5；home capability 1、family 0。（T7 結案：`formal_a_and_b_reload_independently`（T7-3）：START_CHECK 擋票中 `/reload` → 取消、A 票 0（`RELOAD_KEPT_A_CHECK`），之後要親手開關門才再檢查；SUPERPOSITION 中 `/reload` 已 checked HOME 保留（`RELOAD_DROPPED_CHECKED_HOME`）；兩端 reload 後可開新 session（`B_RELOAD_NO_NEW_SESSION`、`A_RELOAD_NO_NEW_SESSION`）。既有 M4 SOURCE、M5 catalog、M6 各 profile、同 U respawn、Nether／End shared、legacy return-only 由最終 pin 完整回歸的既有 gate 全數通過代證（default 166、normal 13、M5 60、M6 35、legacy 1、M6 原生 9 鏈 27 phase）。不勾的原因：(1) 重跑部分以完整回歸的既有 gate 代證，沒有逐項對到具名案；(2)「home capability 1、family 0」在原件中沒有查到 T7 的具名證據，見 M7 note）

- [ ] 變異 projection guard 接受 PENDING、A 使用 B local presence、跳過 A 保護、舊 receipt 促自啟動、錯端比較器、向已抵達者發關膜通知，各由具名正常入口／訊息產生器測試 killed／還原。focused 新 JUnit、兩平台各自M7全GameTest與Windows native／SelfTest；Windows `formal-home-trip` 與 `m5-collapse-probe.ps1 -Only w4,w6`，原 `gates.ps1 -Mode M5GameTest -Label m7-recognition` 的完整 M5 scope 中必有 m5_universe_projection_recognition 具名案例。Ubuntu 以 `formal_projection_checkpoint_unavailable_has_no_side_effects` 核同一普通入口的拒絕、零副作用。（T7 結案：六項變異都有殺手並逐位元還原：projection guard 接受 PENDING（T7-1 M1 `UNVERIFIED_NOT_INERT`）；A 使用 B local presence（T7-1 M2，第一次存活，`83410bb` 強化殺手後以 `A_USES_B_PRESENCE` 殺）；跳過 A 保護（M3 `A_UNPROTECTED_DURING_STAGING`）；舊 receipt 促自啟動（T7-3 r1 以預先宣告的 marker 判 NOT_KILLED，原判保留；同一變異更正 marker 的 r1b 以 `B_NOT_IDLE_AFTER_CLOSURE` KILLED，兩席接受）；錯端比較器（M4，只以 JUnit `collapseAndPassageNeverReturnOnLow` 殺，T7-1 D-8）；向已抵達者發關膜通知（T7-2 x7 `CLOSED_NOTICE_TO_ARRIVED`）。focused：各片的新 JUnit、M7 七段兩輪與各段 SelfTest、Windows 原生各族與 SelfTest；`formal-home-trip` 由 T7-4 A 的 `-Family entry` 兩輪；`m5-collapse-probe.ps1 -Only w4,w6` 在 T7-1 一次性門檻 PASS，最終 pin 由完整回歸的 `m5-collapse` 全量涵蓋；`gates.ps1 -Mode M5GameTest -Label t7-1-gate-m7-recognition` 60 案、recognition 案在 scope 內 PASS。Ubuntu 未採計（暫停雙平台驗證）；Windows 以 `CheckpointPlatformFault` 模擬一案（使用者 12-01 收斂裁示第 2 條），即 Entry 段 `formal_projection_checkpoint_unavailable_has_no_side_effects`（T7-3）。不勾的原因：(1)「兩平台各自 M7 全 GameTest」與 Ubuntu 案不採計；(2) 舊 receipt 的殺手 marker 與預先宣告不同；錯端比較器只以 JUnit 純函式殺，不是「具名正常入口」測試，見 M7 note）

- [ ] Controller 同步、逐檔 stage T7 清單、候選 `feat: 開放已確認投影的正規回程操作`。核 W10、完整 run-all、獨立規格／品質 C/I 清零，push 讀回同SHA CI、兩平台JUnit/GT與封裝、Windows main-only/native必要步驟成功才 closed。（T7 結案：沒有用這個候選 commit，改成 T7-1～T7-4 各片分開 commit、逐檔 stage；`bcae70b..c1bcd9b` 共 29 筆（含照錄收斂裁示的 docs `038830f`；T7-0 與 T7-4 B 段只寫 SDD）。W10 由只讀身分核對（`W10_IDENTITY PASS locks=2199 runtimeOwners=0`）與 run-all 的 `w10-preflight`（exit 0）核對；完整回歸 `run-all-60e798f0…` 自然 `END ALL exit=0`（之前兩次 FAIL、一次依 controller 指示中止、一次電腦重啟中斷，原判保留）；各片審查 C/I 清零；已 push；同 SHA CI 46702435007 依使用者「只重跑失敗的 job 一次（建議）」只重跑 transfer 分片後，Windows 各 job success（`windows-native` 的 JUnit／GameTest 與 Main-only、`m6-native`、`m7-validation`、原生六片與 aggregate）。「兩平台 JUnit/GT 與封裝」：Ubuntu 的 `build`、`m7-validation` 也 success，但未採計（暫停雙平台驗證）。T7 已結案，見 M7 note）

### Task 8: 整分支驗收、人工 smoke 與整合交回


**修改**　`docs/manual-acceptance/2026-11-13-m7-manual-smoke.md`、`docs/implementation-notes/2026-11-13-m7-return-home.md`、`AGENTS.md`、本計畫。依賴 T1–T7 全數 closed，採實際 release JAR、HEAD 與證據，沒有新 production API。（v1.6 追加見檔尾「2026-11-18 v1.6 修訂」節。）
**消費與產出**　讀上方 gate 原件、V01–V11 索引及 H01–H05；產出逐項結果、已知 crash 界線、未驗事項、基準範圍與待核可整合狀態。


- [ ] 先驗具名負控：把複本中的 M7 一例改 skipped、移除 chain／篡改 HEAD、將 GameTest receipt 充當 main-only，各應拒絕；確認 PENDING、失敗或漏 H 列的交付檢查不能記里程碑已完成。只動 fixture，保留原件。（T8：依收斂裁示第 5 條「既有 SelfTest 與 ci-rule 負控已涵蓋的不重做，只補沒涵蓋的」。skipped、移除 chain、篡改 HEAD、GameTest receipt 充當 main-only 四項，由最終 root `run-all-60e798f0…` 實際執行過的 SelfTest 與 ci-rule 負控（例如七段與 Scale 的 `skip`→`M7_GAME_NOT_PASS`、`wrong-head`→`M7_INPUT_IDENTITY`、原生 `negativeChecks=632`、`ci-main-gametest-red`→`M6_MAIN_SCOPE_MISMATCH`）及 T7 的 fixture／clone 負控涵蓋；交付檢查層（`t7-4-accept-check.ps1`）在複本補跑 11 案（`.superpowers/verification/t8-negctl-02d3853d`，`T8_NEGCTL cases=11 asExpected=11 mismatch=0`，原件 hash 不變），失敗與 PENDING 都以具名項目拒絕。不勾的原因：(1)「漏 H 列」沒有工具涵蓋，改由 controller 決定的收尾人工核對（不是使用者裁示）；(2) CI 分片彙總的 `aggregate-missing`、`aggregate-head` 與 M6 刪鏈一案沒有逐案核對（未驗）；(3) 真實 FAIL root 被拒，但不是具名 marker（腳本自身丟錯），見 M7 note）

- [ ] 核 final code pin、重新執行 milestone 完整 run-all／Windows正式當期M7 native/negative oracle（T1 PoC不存在）、兩平台JUnit/GT精確集合／release+sources／Windows獨立main-only（mod list、runtime classpath/argfiles/DLI、exact PID class-load，唯一合法 production ModPresenceProbe）。產出各種集合、hash、全 SHA 與零略過 M7。純 docs 本身豁免 production mutation／另跑 local full，此處明定的是 milestone 最終 full。（T8：依收斂裁示第 5 條第 1 點，`c1bcd9b..HEAD` 在 `src`、`scripts`、`.github`、`build.gradle`、`gradle.properties` 都沒有變更（只有 docs），沒有重新執行，直接沿用 T7 的 `run-all-60e798f0…`（自然 `END ALL exit=0`；SUMMARY 含 `junit=1245`、`release=677entries/629classes sources=284 testmodHits=0 mainOnly=PASS`、`m7native=COMPLETE:65`、M7 七段與 Scale）與同 SHA CI 46702435007 attempt 2（Windows 10 個 job 全 success）當 milestone 最終證據。不勾的原因：(1) 本行要求「重新執行」，改由沿用；(2) 兩平台 JUnit／GT 的 Ubuntu 部分未採計，見 M7 note）

- [x] 對 `2255027..候選` 做 whole-branch 規格／品質審查，檢五個焦點、完整路徑與 V/H 對照。C/I 有事項回 owning task，production 修正再跑完整門檻；任何修正均保舊原判，採新的有效 code pin。文檔列出的 READY 跨檔窗口不可宣稱原子。（T8 勾選：依收斂裁示第 5 條，規格、品質兩席並行各一輪，範圍 `2255027..996e5d7`（code 與 `c1bcd9b` 相同）。規格席 C0／I0／M6：五焦點加焦點 6～10、V01～V15 都對到具名見證，完成定義 (a) 的正式路徑在 production 接通，H 列對到 T8 人工 smoke；品質席 C0／I0／M5。沒有 C／I，不回 owning task；Minor 依收斂裁示記入技術債表。T8 文件沒有把 READY 跨檔窗口寫成原子，見 M7 note）

- [ ] 取得本次人工代操作同意後才由 Claude 操作，使用有備份、已核路徑／鎖／身分的專用世界。紀錄環境、JAR SHA、實際按鍵與畫面、兩端狀態、玩家位置及 evidence digest。沒有同意時交回可審清單，等待授權，保持 T8 OPEN。（T8：使用者選「由 Claude 代操作（建議）」之後才操作；只用新建的專用測試世界（單人 `QC-M7-SP-20261204`、dedicated `QC-M7-MP`），受保護世界沒有開啟；清單與證據記了 HEAD、release JAR SHA-256 `06201CA6…E3B3`、按鍵與畫面、兩端比較器、玩家位置與 log，證據索引 `evidence-index.json` SHA-256 `B0088D35…D615`。不勾的原因：(1) dedicated 世界第一趟回程前沒有備份，只有收尾複本；(2) 路徑、鎖、身分的核對在清單與證據中沒有逐項紀錄（起草者沒有找到），見 M7 note 與人工清單「本輪實際操作」）

- [x] H01 單人 A 探索 → 真 B → HOME → B 膜 → A；觀察到達 title、同XYZ、A 容器內容，另列 A 原門當時關閉之落點／碰撞實況，重登與完全重啟實際存檔世界。任何玩法變更需求先交使用者。（T8 勾選：人工清單 H01 子項 1～10 全 PASS（輪次一單人）：到達 title「已回到原本世界。」、A 同 XYZ 與朝向、A 箱子內容不變、收據多一個、存檔退出重進與完全重啟都仍在 A；A 原門關閉時的落點在輪次二另列（門格內，約 1 秒內被推進艙內約 1.1 格，無傷，系統不開門）。沒有玩法變更需求；送回 B 的位置與清單原預期不同，清單預期已改成實際行為（controller 處置，不是使用者裁示），見人工清單與 M7 note）

- [ ] H02 A 未載入、啟動前 OFF、選前 OFF、選後 OFF 四案各核行為；selected 後 disabled／管理員拆除停止，B 普通開門、鎖釋放、歷史保留，修 A 不復活；有效 Buff 新操作新 SID。（T8：人工清單 H02 a～d 四案 PASS；e 選門後停用 PASS（還沒過膜的 P1 收到「回程已停止，回家的選擇已保留。」、留在 B，B 門一般開門，收據保留）；g 修 A 不復活、沿用有效藥效親手關門開新回程 PASS。不勾的原因：「管理員拆除停止」沒有實測：旅程中 A 受保護，生存與創造模式都拆不掉（H02 f），選做的「收尾後拆 A」沒做；比照 T7 :391 只做停用的判定，見人工清單）

- [x] H03 dedicated 兩人一跨一留、其他端同時啟動被 busy 拒絕，原期限到已跨者不回拉、未跨者留 B。（T8 勾選：人工清單 H03 1～4 全 PASS（輪次二，release JAR dedicated 兩人）：一跨一留、只有過膜者有標題；通道期間 P1 在 A 親手開關門，A 不出發、比較器 11（「這座艙已有旅程進行中」被 Controller 字句蓋掉，技術債表已列）；到期時留下者收到「量子通道已關閉。」，已過膜者不被拉回，B 門一般開門，收據多一個。收尾後 A 自動再出發記為規格行為的提醒，見 M7 note）

- [x] H04 B 牛奶／Buff 到期回 B，記錄兩個不同 world 身分；B 與 A 各一次 `/reload` 後開新 session，A 一般探索正常。（T8 勾選：人工清單 H04 第 1～3、5、6 步 PASS（輪次一）：牛奶與藥效到期都整組回 B、不退回藥效、不上鎖；B 是 `quantumchamber:universe/<UUID>/overworld`、A 是 `minecraft:overworld`，兩艙 Controller 同座標同朝向；B、A 各一次 `/reload` 後都開了新旅程，A 一般探索正常，log 沒有 M6 設定 lifecycle WARN。選做的第 4 步與走廊死亡第 7 步見人工清單）

- [x] H05 以 release JAR、真 client、main-only 實跑；看唯一可辨識 HOME 門、其他位置為牆、B 量子膜與回家 title，不能用 testmod run 抵用。（T8 勾選：人工清單 H05 1～5（輪次二）：repo 外 dedicated 伺服器的 `mods/` 只有 fabric-api 與 release JAR（SHA-256 `06201CA6…E3B3`），mod 清單沒有 testmod、沒有 mixin 錯誤；client 是同 HEAD、不帶 testmod 的開發 client（比照 M6）；青色面板的 HOME 門、唯一 HOME 門與其他門位的基岩牆、可穿過的 B 量子膜、回家標題都有截圖。準備中（不可穿過）的膜沒截到（與通道開啟在同一秒），見人工清單）

- [x] Controller 更新 note／入口／人工清單，逐檔 stage T8 清單，提交 `docs: 記錄 M7 完整驗證與人工結果`。文件一席獨立審查、定向核文件連結與證據、正常 push，同 SHA CI 全部 required job 成功才關 task。保留未解實測差異，不提前勾選。（T8：README、M7 note、本計畫、AGENTS 與人工清單的文件更新已起草；文件一席審查結果 C0／I1／M10，fix1 窄審關閉 I-1、另查出的 I-2 由 controller 補列後同席確認。2026-12-05 整合結案時勾選：commit `f2b2c1c` 只含這五份檔，已正常 push；同 SHA CI 47320260196 attempt 1 唯一失敗是 Windows `m7-validation` 的 Passage 段，controller 只重跑該 job，attempt 2 的 12 個 job 全 success。這個勾選以「單一 job 重跑規則的 pin 指 commit」為前提；若照 code pin 讀，`c1bcd9b` 的一次已用掉，這次應停下、本行改回不勾。兩種讀法見 M7 note「最新：M7 整合與工作樹退役（2026-12-05）」節。已裁示：使用者 2026-12-05 選「每個 commit 各一次（建議）」，這次重跑合規，本行維持勾選（2026-12-06 M8 Step0 補記））

- [x] 收尾證據齊全後分別取得 main ff-only、tag 授權；先核主 checkout 的 6 份未追蹤原檔與 note hashes，有阻擋照 note 交使用者決定。整合後讀回遠端 main／tag object 與 peeled，docs 寫真實順序。worktree 退役獨立授權；M8 另確認。PR／LICENSE 未經特別指示不建立。（T8 時不勾：main ff-only、tag `m7` 依收斂裁示第 5 條「照舊各自另問我」，起草時都還沒有問；worktree 退役另行授權。2026-12-05 整合結案時勾選：使用者 2026-12-04 以三題分別裁示 main、tag、工作樹，都選建議項；6 份未追蹤原檔與「納入 git 的使用者檔案」節的 SHA-256 相符，移到 repo 外備份後 main 以 `--ff-only` 前進到 `f2b2c1c`；遠端 main `f2b2c1c`、tag `m7` object `33fc7c682b1ee661dd8a3b44e75604fbfa1e8d28`、peeled `f2b2c1c` 都已讀回；工作樹依第 3 題刪除；沒有建立 PR 或 LICENSE；M8 另確認。真實順序見 M7 note「最新：M7 整合與工作樹退役（2026-12-05）」節。main 快轉的前提「CI 全綠」同受 :424 那個重跑讀法影響；使用者 2026-12-05 已裁示採「每個 commit 各一次（建議）」，前提成立，本行維持勾選（2026-12-06 M8 Step0 補記））

## 驗收索引

| 規格 | 可驗條件與 owning task |
| --- | --- |
| V01 | T1 邊界實測、T2 schema1–6／單檔、shared writer／64 lease remap／close 餘額、舊 build 拒6；T5 live remap 拒絕保持原 mapping。 |
| V02 | T3 exact COMPLETE/canonical registry/live B 及所有拒絕，T7 正式開門防線與零 registerOrigin。 |
| V03 | T3 200 ticks 與 A FULL，T4 lifecycle latch／開服 enable fence，T6 late-full-prepare 與原期限，T7 LOW／disabled 分流。 |
| V04 | T5 exact B、JOIN 下一 tick、取消／牛奶／藥效、跨 JVM 回收；T7 原 A SOURCE regression。 |
| V05 | T3 A/B、B/B、既有占用；T5 stale mapping/玩家/全 cohort／A 入隊後 OFF；T4/T7 ordinary 拆 A 拒至收尾。 |
| V06 | T3 4／64／256／4096、200/1200、全部釋放路徑；T5 reload、T6 UNKNOWN 退避與終局。 |
| V07 | T6 canonical target、四 outcome 實際移動／rollback evidence、零 A 改寫與零 catalog 副作用；T7 正式再驗。 |
| V08 | T5 四朝向 station1 25 格與入口零交集，其他頁為牆／無候選；T7 A 一般候選／profile／SOURCE 回歸。 |
| V09 | T6 四朝向、空／流體／跳、兩人／騎乘／外人、實體防夾／關門／LOW／到期；T7 真入口比較器與提示。 |
| V10 | T4 正式 close 全切點、>4096 旅程、任意改 evidence 拒絕與重啟 fence；T5 partial return；T6 三個真正獨立移動窗口、曾READY不可重開；T7 新 SID 沿 Buff。 |
| V11 | T2 travel1、T7 family0、shared Nether/End、舊 session、U respawn；T8 final full 獨立核清單。 |
| H01–H05 | 各次實際操作及單人、兩人、release 的不同證據由 T8 同名五列逐項採計，逐列須有結果與實際原件。 |

本計畫列的是待執行工作。SDD 的 `progress.md` 記錄實際 task、fix round、review／hash／CI 與阻點，tracked 文件由 controller 按事實同步。

## 2026-11-18 v1.6 修訂：新增 Task 4A／4B 與 T5～T8 追加項

依 spec「2026-11-18 v1.6 遊玩條件組合裁示（依使用者裁示）」節（下稱 v1.6 A～G）；使用者原文見 M7 note「最新：spec v1.6 修訂（2026-11-18）」節與「遊玩條件組合分析與使用者裁示（2026-11-18）」節。本節只增補，放在檔尾，前面各節行號不變；各 task 原有核取項不變，追加項與原項同樣由 controller 依實際證據勾選。

執行順序改為 T4 → T4A → T4B → T5 → T6 → T7 → T8。這是 controller 的排序，不是使用者裁示。T4A、T4B 都是 production task，走完整門檻。

AccessDenied 單次重跑規則的適用範圍：使用者 11:5x 第 4 題選「M7 從現在起適用（建議）」，選項說明原文是「M7 剩下的 T5～T8 都照這條。」提問時還沒有 T4A、T4B。controller 讀為「M7 剩下的所有 task」，含 T4A、T4B，依本檔 :18 與 AGENTS 的規則執行。這是 controller 的讀法，不是使用者裁示，會在下次回報時告知使用者。

### Task 4A: 親手重新關門 latch 與永久封存解除（含 M6 已出貨行為修正）

**新增**　`J/chamber/M7RearmLatchTest.java`、`J/superposition/M7SealReleasePredicateTest.java`、`G/{M7RearmGameTests,M7SealReleaseGameTests}.java`。「只剩永久封存」的判定抽成同 package 可單測的純函式，供 JUnit 逐一覆蓋。

**修改**　`P/chamber/{ChamberControllerBlockEntity,ChamberPowerCoordinator,WorldChamberDoorAdapter,ChamberDoorService,ChamberSessionGateway}.java`、`P/superposition/SuperpositionSessionManager.java`、`P/collapse/{OriginDoors,HomeRootFence,CollapseService}.java`、`J/chamber/ChamberPowerCoordinatorTest.java`、`src/testmod/resources/fabric.mod.json`、`S/m7-inventory.json`。runner 若仍有硬編清單，最小同步 `S/{gates,m7-ci-gametest}.ps1`，與 source／XML exact 同審。

**消費**　T2 journal 全體讀者、T3 `globalChamberBusy`、T4 root fence，以及既有 `OriginDoors`／`PassageService` 的終局路徑。

**產出**　Controller BE 的 latch：設定 public、清除 package-private；`SessionActions` 新增 latch 與「只剩永久封存」兩個查詢；gateway 新增 `permanentlySealedOnly(MinecraftServer,UUID): boolean`（default false）。T5～T7 只經這組 API 設定與檢查 latch。

- [x] RED：`prepare_participant_close_requires_player_reclose_windows`、`passage_participant_close_requires_player_reclose_windows`、`permanent_sealed_origin_dismantles_after_disable_and_power_off`；先在現行程式記具名失敗。「取消後立刻再出發」是推論：若前兩案在現行程式上不會自動出發，保留原件、回報 controller，比照 T4 的處理改以守門測試加 production mutation，不得改 fixture 硬造失敗。T4 的先例：GameTest 版 `permanent_seal_cannot_be_archived` 的 RED 不成立，改由 JUnit `M7CloseMatrixTest.permanentSealCannotBeArchived` 守門加 Phase A M4 mutation（:253 行末註記）。原地重建的座標權威案（`rebuilt_chamber_door_ignores_released_seal_after_restart_reapply`）在 T4A 之前不可達：在「已有解除路徑、尚未加座標核對」的中間候選上取得具名 RED；若實作順序取不到，改以變異「拿掉座標核對」證明並記下原因。（2026-11-18 T4A 勾選：前兩案在 `7a0e39d` 以 `REARM_DEPARTED_AFTER_PARTICIPANT_CLOSE` 失敗，取消後立刻再出發在 Windows 證實；永久封存案第一次是測試自己的診斷 NPE，原 root 保留，`fc78e13` 只改訊息順序後以新 nonce 取得 `PERMANENT_SEAL_NOT_RELEASED`；原地重建案在中間候選 `4acf64a` 取得 `REBUILT_DOOR_CHANGED_BY_RELEASED_SEAL`。root 見 M7 note「最新：T4A CLOSED（2026-11-18）」節。）

- [x] Controller BE 新增 NBT 布林 `RearmRequiresPlayerClose`（缺 key 讀成 false）。供電協調在 `candidateRetryRequiresLow` 之後、資格預覽之前，latch 為真回 IDLE；`startClaimed` 的同一個條件式也拒絕。DISABLED 優先回 INVALID；斷電不清 latch。

- [ ] `OriginDoors.terminateByDoor` 成功時、排入關門之前，設定原艙 latch；Controller 未載入時，在 `CLOSE_AFTER_TERMINAL` 的 `applyTarget` 之前補設。其他終局不設；未選門的整組返還也不設（v1.6 E）。（2026-11-18 T4A 未勾：終局時上鎖已實作，變異「改成排入關門之後才上鎖」被 `prepare_participant_close_requires_player_reclose_windows` 殺掉；Controller 未載入時的補設也已實作（`CLOSE_AFTER_TERMINAL` 套用前一律呼叫冪等的 `latchRearm`，不另設 pending 旗標），但沒有具名測試單獨覆蓋；依審查 4 的分析，拿掉補設或把它移到 `applyTarget` 之後，這兩個單獨的變異都不會被殺（這兩個變異未實跑，是審查 4 的靜態分析）。審查 4 判定風險低、不擋結案，補註解交 T4B Step 0（審查 M-2）。）

- [x] `WorldChamberDoorAdapter.toggleDeferred`：攔截回 PASS、`ChamberDoorService.toggle` 成功，而且整面門由開切成關時，在延後刷新之前清 latch（`toggle` 帶出切換後的狀態）。系統 `apply`、攔截 HANDLED／REFUSED、由關切成開都不清。

- [x] 永久封存解除：gateway 查詢只在該艙每一列都是已 checked 的永久封存，而且沒有 runtime、provisional、reservation 時為真。協調器的 COLLAPSE 與 BUSY 分支在 disabled 且 LOW 時設 OFF、回 INVALID；`HomeRootFence` 的拆除防線對同一條件放行；舊列（M5／M6）進入與開服時的 ERROR 字句（`CollapseService.java:1044,1100`）補解除路徑。HOME 永久封存目前沒有產生點與 ERROR，字句屬 T6 追加項。封存列、各 ledger、HOME 收據都不寫、不刪。（2026-11-18 T4A 勾選：ERROR 字句的解除路徑沒有具名斷言（審查 M-8，交 T4B Step 0），以 GameTest 的 log 原件證實進入時與開服提醒兩種 ERROR 都帶解除路徑；其餘子項的具名測試與 mutation 見 M7 note「最新：T4A CLOSED（2026-11-18）」節。）

- [ ] 原艙座標的門權威（v1.6 D，controller 的決定）：以原艙座標找到的舊列（M5／M6／M7），只在 registry 在該 frame 上仍登記同一個 Chamber UUID 時才取得門權威；否則視為無主，不攔截、不重套、不代關。涵蓋 `OriginDoors.sessionAt`、`watchDoor`／`reapplyDoor` 與待套用門的套用。保留「同位置可重建」。（2026-11-18 T4A 未勾：三處都已涵蓋，座標核對的兩個變異都被殺；但待套用門的核對只擋關門與套上量子膜的目標（`CLOSE_ON_SEALED`、`CLOSE_AFTER_TERMINAL`、`PASSABLE`），開門類目標維持原行為，比本行與 spec v1.6 D 的「待套用門的套用」窄。審查 3(a) 判定接受，記為 controller 讀法（spec G 節第 7 點）；另外 registry 紀錄的 ORIGIN、未拆除兩個子條件沒有具名測試（審查 M-3）。兩者都交 T4B Step 0。）

- [x] GREEN：上述 RED，加上下列具名案例。（2026-11-18 T4A 勾選：上述 RED 與下列案例共 14 個 GameTest、4 個 JUnit 在 `c091581` 全部通過；兩平台的 11 案在 Ubuntu 由 `099252f` 的 CI 44281662893 驗到；盤點沒有找到依賴取消後同艙自動再出發的既有案例。:481 是「或」，`applyTarget(CLOSED)` 那一支成立（`M7RearmGameTests.java:224-226`）。另以授權的直接寫方塊（`M5GameTestSupport.writeDoor`）代替 spec V12 的 `/setblock`（已供電的登記艙受保護，`/setblock` 會被拒絕）；這是 V12 字面上的差異，記在 M7 note「最新：T4A CLOSED（2026-11-18）」節的「GREEN」小節（審查 M-9）。）
  - latch（GameTest）：
    - `participant_close_latch_shows_idle_until_player_reclose`（兩平台）；
    - `rearm_latch_survives_power_cycle_enable_toggle_and_system_writes`；
    - `latch_survives_player_open_then_system_close`：上鎖後玩家開門，再由系統 `applyTarget(CLOSED)` 或 `/setblock` 關門，仍不出發；
    - `formal_start_refuses_latched_origin`：直接呼叫正式 `start`，被拒，零副作用；
    - `rearm_latch_survives_datapack_reload`：沿 M6 既有 `/reload` GameTest 的觸發方式。
  - 永久封存解除（GameTest）：
    - `permanent_sealed_stays_protected_while_enabled_or_powered`；
    - `retryable_or_unchecked_seal_never_released`；
    - `home_permanent_seal_allows_root_removal_after_disable`；
    - `rebuild_after_release_gets_new_identity_and_is_not_busy`。
  - 原地重建的座標權威（GameTest）：
    - `rebuilt_chamber_door_ignores_released_seal_after_restart_reapply`：解除、拆除、原地重建後，模擬重啟的第一次觀察與 chunk 重新載入，新艙的門都不被舊封存列改動；
    - `rebuilt_chamber_prepare_participant_close_still_cancels_windows`：新艙 PREPARE 中參與者關門照常取消。
  - JUnit：
    - `latchedOriginReturnsIdleWithoutStart`、`permanentSealOnlyReachesOffWhenDisabledAndLow`、`nbtRoundTripAndLegacyDefault`；
    - `M7SealReleasePredicateTest.onlyCheckedPermanentRowsQualify`：舊列四種與 HOME 三種永久原因逐一為真；可重試與 restart-only 原因、DORMANT、WAITING、pending、roll-forward、隔離、混有其他列、有 runtime／provisional／reservation 逐一為假。

  盤點既有 M5／M6 GameTest 與原生鏈是否依賴「取消後同艙自動再出發」；有就逐案列出交 controller 處置，不得自行改舊斷言。新案放 M7 run，不改 M5 run 的 60 案集合。

- [ ] 變異 production，每一項都要由對應的具名測試 killed，逐位元還原：（2026-11-18 T4A 未勾：14 項都逐位元還原，13 項由表列的全部具名測試殺掉；「忽略 rollForwardPending」只由 JUnit 殺掉，GameTest 沒有殺到，審查 3(b) 判定為可達狀態下的等價變異，見表內該列。focused 兩輪在乾淨 pin `c091581` 上全過。）

  | 變異 | 殺掉它的具名測試 |
  | --- | --- |
  | 拿掉協調器的 latch 檢查 | `prepare_participant_close_requires_player_reclose_windows`、`latchedOriginReturnsIdleWithoutStart` |
  | 任何方向的切換都解鎖 | `latch_survives_player_open_then_system_close` |
  | 系統 `apply` 也解鎖 | `rearm_latch_survives_power_cycle_enable_toggle_and_system_writes` |
  | 改成排入關門之後才上鎖 | `prepare_participant_close_requires_player_reclose_windows` |
  | `startClaimed` 不看 latch | `formal_start_refuses_latched_origin` |
  | 斷電清 latch | `rearm_latch_survives_power_cycle_enable_toggle_and_system_writes` |
  | `readNbt` 不讀新 key | `nbtRoundTripAndLegacyDefault` |
  | 可重試原因也放行 | `M7SealReleasePredicateTest.onlyCheckedPermanentRowsQualify`、`retryable_or_unchecked_seal_never_released` |
  | enabled 或供電時也設 OFF | `permanent_sealed_stays_protected_while_enabled_or_powered`、`permanentSealOnlyReachesOffWhenDisabledAndLow` |
  | 忽略 rollForwardPending | `M7SealReleasePredicateTest.onlyCheckedPermanentRowsQualify`、`retryable_or_unchecked_seal_never_released`（2026-11-18 T4A：GameTest 沒有殺到，在可達的 journal 狀態下是等價變異，只由 JUnit `onlyCheckedPermanentRowsQualify` 殺掉；審查 3(b) 判定成立，不必以反射造出不可達的狀態） |
  | 任何 HOME 列都放行拆除 | `home_permanent_seal_allows_root_removal_after_disable` |
  | 解除時改寫封存列 | `permanent_sealed_origin_dismantles_after_disable_and_power_off`（封存列位元組不變） |
  | 拿掉 `sessionAt` 的座標核對 | `rebuilt_chamber_prepare_participant_close_still_cancels_windows`（只有舊封存列在 `OriginDoors.sessionAt` 的走訪順序排在新 session 之前才殺得到；案例要先斷言或建構這個順序） |
  | 拿掉重新套用與待套用門的座標核對 | `rebuilt_chamber_door_ignores_released_seal_after_restart_reapply` |

  focused 跑兩個新 GameTest 類、`ChamberPowerCoordinatorTest`、`M7RearmLatchTest`、`M7SealReleasePredicateTest`、M7 全集合，以及受影響的 M5 door／passage 案例。

- [ ] Controller 同步、逐檔 stage T4A 清單、候選 `fix: 取消與回家後須親手關門才再出發，永久封存可停用拆除`。核 W10、完整 run-all、獨立規格／品質 C/I 清零、push 並核同 SHA CI 才 closed。（2026-11-18 T4A 未勾：沒有用這個候選 commit，改成 RED 兩筆、fix 兩段與 fix1 共五筆分開 commit（`5ae0a04..099252f`），逐檔 stage。run-all 的 `w10-preflight` step exit 0；完整 run-all 在 `c091581` 自然 `END ALL exit=0`；獨立審查 C/I 清零；已 push。但 CI 不是 production pin 的同 SHA：`c091581` 的 44259424086 FAIL 原判保留，結案採 fix1 `099252f` 的 44281662893（十個 job 全部 success），fix1 只改 testmod，依 B+C 採計，這是 controller 的判定。報告與證據 root 改用 `t4a-v16-*`，避免覆寫 T4 Phase A 的唯一原件。）

### Task 4B: 回程收尾的 B 有界票

**新增**　`P/collapse/HomeEntryTickets.java`、`G/M7HomeEntryTicketGameTests.java`。

**修改**　`P/collapse/{HomeClosure,HomeRootTickets}.java`、`P/corridor/{SlotAllocator,CorridorPageManager}.java`、`P/superposition/SuperpositionSessionManager.java`（初始化）、`J/corridor/M7HomeCoverageTest.java`、`G/{M7HomeProbe,M7HomeChainPhases}.java`、`src/testmod/resources/fabric.mod.json`、`S/{m7-inventory.json,m7-home-probe.ps1,README.md}`。新增原生列 `restart-close-unloaded-b` 會改變硬編的 46 列／92 phase，所以另改 `S/run-all.ps1`（:55-64 summary step 重驗、:294-301 `m7-home-native` step）與 `.github/workflows/build.yml`（:120 `m7-home-native` 的四片分配、:263 aggregate 的 `rows=46 phases=92`）。

**消費**　T3 root coverage 與 A 票、T4 `HomeClosure.converge`、開服集合與 `ChunkSaveCheckpoint`。

**產出**　`HomeEntryTickets.acquire(MinecraftServer,UUID,HomeSessionRecord.EntryEndpoint,Purpose): Optional<Lease>`，`Purpose` 恰為 CLOSE_CONVERGE／RESTART_VERIFY；`Lease.full()`、`close()` 在 server thread。`CorridorPageManager.reserveRootCoverage` 改收 world＋chunk。

- [x] RED：`close_loads_unloaded_b_with_bounded_ticket`（現行 B 無人無票時永遠 pending）、`entryAndRootSameXzDifferentWorldCountSeparately`（現行同 chunk long 會去重）。（2026-11-19 T4B 勾選，controller 的決定，比照 T4A :465：兩案都取得具名失敗，GameTest 是 `CLOSE_PENDING_WITHOUT_B_TICKET`，JUnit 是 `expected: <2> but was: <1>`，兩個 root 都記有 HEAD `6c6051f`。揭露：RED commit `8e12954` 本身不能建置（testmod 不能編譯，已 push，審查 M-6），具名 RED 在只補逾時回呼的 test-only 修正 `6c6051f` 上取得；`71d5b90..6c6051f` 沒有 `src/main` 變更，production 的行為與 `70ed3d9` 相同（`71d5b90` 改了 3 個 `src/main` 檔，只限 Javadoc、註解與可見性）；GameTest RED root 的 thresholds 在重新保持 B 之後才記。見 M7 note「最新：T4B CLOSED（2026-11-19）」節。）

- [x] coverage key 改為 world＋chunk；A 票傳 overworld。既有走廊與 A 票的計量不變：同 world 同 chunk 才去重，不同 SID 各記責任。（2026-11-19 T4B 勾選：`SlotAllocator.RootChunk(Identifier, long)`、`reserveRootCoverage` 改收 world＋chunk、A 票傳主世界，審查第 2 節以程式核對；JUnit `M7HomeCoverageTest` 4 案（含新案 `entryAndRootSameXzDifferentWorldCountSeparately`）在 GREEN 與 focused 兩輪都通過；變異「coverage key 拿掉 world」被該新案殺掉。）

- [ ] B 收尾票只在 v1.6 C 的兩種情況取；取前釋放同 SID 的 A 票。≤4 refs、200 ticks、非建立 FULL 查詢；與 A 票合計 64 份／256 refs、共用 4096。checked 移除、失敗進退避、租期到、列不再適用、reload、stopping 都冪等釋放；退避期間不持票。（2026-11-19 T4B 未勾：各子項都已實作，審查第 3 節逐項核對；取前釋放 A 票（變異殺手）、≤4 refs（斷言 `refs<=4`）、64 份與 4096（JUnit 與 budget GameTest）、checked 移除（變異殺手）、reload（具名 GameTest）都有證據。但沒有案例在持票中發生門、移除或交接失敗時核對釋放（審查 M-2，讀測試可證）；變異只實跑了兩處一起拿掉的合成版，「失敗進退避時釋票」與「租期到時釋票」各自單獨拿掉預期會存活，這兩個單點變異未實跑，是審查 M-2 與 implementer 的讀碼分析；SERVER_STOPPING 只以反射呼叫票 owner 的 `closeAll(server, true)` 驗證，不是真的停服；開服集合中已有 StopReason 的 SEALED(AUTHORITY_UNREADABLE) 仍先走 RESTART_VERIFY（審查 M-1）。M-1、M-2 交 T5 Step 0。）

- [ ] 取不到或 200 tick 未 FULL：WARN（同 SID 同原因一則）並沿 `HomeClosure` 的 per-SID 退避重試；達 12000 上限仍失敗再記一則 ERROR（每 instance 每 SID）。期間保留 CLOSE、busy 與 A 保護。（2026-11-19 T4B 未勾：`close_ticket_never_full_releases_and_backs_off` 斷言 WARN 恰一則、退避 200、推到 12000 的那次失敗記 ERROR 恰一則，`close_ticket_budget_exhausted_warns_and_retries` 斷言取不到時 WARN 恰一則、退避到期才重取；變異「逾時不記 WARN」被殺。但 CLOSE_CONVERGE 路徑在票 FULL 之後遇到決定性的非 VALID 會持票到期才退避，WARN 去重只比上一個鍵，兩種 WARN 交替各記一次，嚴格說不符「同 SID 同原因一則」（審查 M-3，交 T5 Step 0）；ERROR 記在第一次把退避推到 12000 的那次失敗，是 implementer 的讀法，審查 4(b) 判定可接受；期間保留 busy 沒有逐 tick 斷言，只在最後核解除 busy。）

- [ ] GREEN：上述 RED，加上 `close_ticket_never_full_releases_and_backs_off`、`close_ticket_budget_exhausted_warns_and_retries`、`close_ticket_released_on_reload_and_stop`，以及開服時曾 READY 的 AUTHORITY_UNREADABLE 列走 RESTART_VERIFY。T4 既有 39 列原生鏈（B 由測試票保持載入）行為不變。Windows 原生新增 1 列 `restart-close-unloaded-b`：READY 時 crash、重開時 B 無人，收尾完成、A 解除 busy、Crossed 不重播。這列先依 T5 Step 0 第 5 點定 SelfTest 餘量策略；超過 479 交使用者裁示。（2026-11-19 T4B 未勾：GameTest 6 案（上述 RED、本行三案、RESTART_VERIFY，加 plan 外新增的 `close_ticket_releases_the_root_ticket_first`）與 JUnit `M7HomeCoverageTest` 4 案在 `e3eea5a` 全過，Ubuntu 由 CI 44362426613 驗到；RESTART_VERIFY 以反射把 SID 加進開服集合驗證。原生新列加入後，完整回歸 47 列／94 phase COMPLETE，既有 39 列 close 矩陣也在其中。但本行要求的「先依 T5 Step 0 第 5 點定 SelfTest 餘量策略」在 T4B 沒有做，只做了 ≤479 的檢查（單份 384、CI 門態彙總 434）（審查 M-5）。之後使用者 2026-11-19 11:5x 選「上限改 1000 個＋時限 120 秒（建議）」，題目與選項原文見 M7 note「最新：T4B CLOSED（2026-11-19）」節的「SelfTest 負控上限的使用者裁示（2026-11-19 11:5x）」小節；實作與補負控排在 T5 Step 0 第一項，這個排序是 controller 的決定，不是使用者裁示。）

- [ ] 變異 production：coverage key 拿掉 world；退避期間持票；CLOSE 未 checked 就取票；不先釋放 A 票；逾時不記 WARN；移除後不釋票。各由具名測試 killed，逐位元還原。focused 跑新 GameTest、`M7HomeCoverageTest`、`ProjectionProtectionIndexTest`、M7 全集合與新原生列＋SelfTest。（2026-11-19 T4B 未勾：六項都由具名測試殺掉並逐位元還原（三檔 `sha256sum -c` OK），focused 兩輪在乾淨 pin `e3eea5a` 上全過。但「退避期間持票」與「CLOSE 未 checked 就取票」都是兩處合成的變異，原件只有合成版；「退避期間持票」有一種實現方式（只拿掉 `backOff` 的釋放）沒有任何案例在持票中遇到門、移除或交接失敗時驅動到（審查 M-2，讀測試可證）。單改一處會被另一個釋放點補上、這個單點變異預期會存活，都未實跑，是審查 M-2 與 implementer 的讀碼分析，比照 :469 的寫法。「不先釋放 A 票」的殺手是 plan 外新增的 `close_ticket_releases_the_root_ticket_first`；「CLOSE 未 checked 就取票」要靠 `e3eea5a` 新增的每 tick 結束時觀察才殺得到。）

- [ ] Controller 同步、逐檔 stage T4B 清單、候選 `feat: 回程收尾以有界票載入投影端`。核 W10、完整 run-all、獨立規格／品質 C/I 清零、push 並核同 SHA CI 才 closed。（2026-11-19 T4B 未勾：沒有用這個候選 commit，改成 Step 0、RED、RED 編譯修正、本體、testmod 共五筆分開 commit（`70ed3d9..e3eea5a`），逐檔 stage；本體 `0f04037` 的訊息是 `feat(m7): 回程收尾以有界票載入投影端（T4B，spec v1.6 C）`。完整回歸第一次 `run-all-902b2e39…` 在 M5 GameTest FAIL，原判保留；依使用者 2026-11-19 06:3x 裁示換新 nonce 重跑一次，`run-all-b90f443e…` 自然 `END ALL exit=0`，兩次的 `w10-preflight` 都 exit 0。獨立審查 C/I 清零；已 push；同 SHA CI 44362426613 十個 job 全部 success。）

### Task 5 追加項

- [x] （v1.6 A）`startHome` 在任何 claim、ticket、reservation 或 ARMING 之前，B Controller 的 latch 為真就受控拒絕，與 A 的 `startClaimed` 同序。具名 `start_home_refuses_latched_entry`；變異拿掉守門，須被 killed。（T5 結案勾選：T5-2 的 `start_home_refuses_latched_entry`；它在 RED commit 的 stub 上會通過，所以以變異 M3（拿掉 latch 守門）代證，M3 由它殺掉、逐位元還原；檢查順序 latch → `unsupportedReason` → claim（C11）由 T5-2 規格審查第 2 節核對，見 M7 note）
- [x] （v1.6 C）T5 Step 0 第 6 點（B1 假設 (c)）改為：以 T5 的正式 B 來源票重驗 COLLAPSING／ARMING 的開服返還。「重開時 B 無人無票」的收尾已由 T4B 的 B 收尾票處理，不再期待 pending。（T5 結案勾選：T5-5 原生 `corridor-arming`（ARMING）與 `corridor-collapsing-partial`（COLLAPSING）的 reopen 不加測試票，B 由正式 B 來源票載入：`bTicketFormal`（world＝B、Controller chunk、晚於開服）、`bLoadedByFormalTicket`，fix1 另加 `bNotLoadedAtStart`；變異 M1（不取 B 票）、M2（取在主世界）被殺。「B 無人無票」的收尾由 T4B 原生列 `restart-close-unloaded-b` 處理，見 M7 note）

B 門攔截屬 T6；T5 期間 B 門照一般門，T5 的 GameTest 不斷言攔截。

### Task 6 追加項

**修改追加**　`R/lang/{zh_tw,en_us}.json`（`message.quantumchamber.m7.chamber_busy`，T7 尚未加入時由 T6 先加）。本 Task 原「**修改**」行（:338）也以行末附加指向這裡。

- [x] （v1.6 A）每次對 A 發起 HOME 跨越之前，在 A FULL 已核的同一步驟冪等設定 A 的 latch。具名 `home_arrival_requires_player_reclose_at_a`：A 門原本關著、到達者有剩餘藥效、A 供電；收尾後 A 比較器 3、不出發，親手開關一次才出發。原 GREEN（:359）的「HOME A-write hooks=0」不計 latch 欄，另斷言 A 的方塊、門、容器與 registry 都不變。變異拿掉 A latch，須被 killed。（T6 結案勾選：T6-5 的 `home_arrival_requires_player_reclose_at_a`：RED `32d941f` 以 `ARRIVAL_NOT_MOVED` 失敗；GREEN 斷言跨越前 A 已上鎖（`ARRIVAL_A_NOT_LATCHED`）、收尾後沒有親手開關就不出發（`ARRIVAL_DEPARTED_WITHOUT_RECLOSE`）、A 上鎖且比較器 3（`ARRIVAL_NOT_IDLE`）、只開門不出發（`ARRIVAL_DEPARTED_ON_OPEN`）、親手開關一次才出發（`ARRIVAL_RECLOSE_DID_NOT_DEPART`），A 的方塊、門與容器（`ARRIVAL_WROTE_ROOT`，latch 欄不計）與 registry（`ARRIVAL_WROTE_REGISTRY`）不變；變異 m3 拿掉 A latch 以 `ARRIVAL_A_NOT_LATCHED` 被殺、逐位元還原，見 M7 note）
- [ ] （v1.6 B）`OriginDoors.door` 在舊列找不到所屬 session 時，查 exact Entry 相符的 HOME 列，交純函式 `homeDoorAction`；擁有期間由 `HomePassage` 提供（HOME 準備含 A 預載、HOME_CHECK_WAIT、B PREPARE 膜，以及未到期的 READY；B 斷電等待不在期間內）。參與者 → `onParticipantClose`（Phase PREPARE／PASSAGE）；非參與者 → REFUSED 並顯示 `message.quantumchamber.m7.chamber_busy`；期間外 PASS；攔截不持同 SID guard；journal 不健康 PASS。（T6 結案：T6-4 在 `OriginDoors.door` 的舊列查找之後接 `homeDoor`（`OriginDoors.java:475–508`），交純函式 `homeDoorAction`（:463）；擁有期間由 `HomePassage.owns`（`HomePassage.java:1185`、:1204）提供。具名見證：HOME_CHECK_WAIT 在期間內（m1，`home_b_door_participant_cancels_during_check_wait`）；B 斷電等待在期間外（m2，`WAITING_PARTICIPANT_INTERCEPTED`）；跳過 HOME 查找（m4）與參與者改以「人在艙內」判定（m5）由 `home_b_door_participant_cancels_during_prepare_and_passage` 殺；參與者以事件中的 `ServerPlayerEntity` 與 Phase 呼叫 `onParticipantClose`（:494）；非參與者 REFUSED 並送 `chamber_busy`（m3、m10 `CHAMBER_BUSY_NOT_SENT`）；期間外 PASS（`home_b_door_passes_outside_owned_window`；走廊期間由 T6-5 補 `CORRIDOR_DOOR_INTERCEPTED`）；攔截不持同 SID guard（m8 `GUARD_HELD_DURING_INTERCEPTION`）；journal 不健康 PASS（m9 `JOURNAL_UNHEALTHY_INTERCEPTED`）。不勾的原因：擁有期間包含「未到期的 READY」，但「已到期的 READY 在期間外、照一般門」沒有具名案；`owns` 的「世界時間 < expires」只在 T6-4 規格審查以讀碼確認（controller 決定從嚴不勾）。另外 `homeDoor` 的例外路徑沒有測試（T6-4 品質 M-6），不在本行字面內，見 M7 note）
- [ ] （v1.6 B）膜規則與暫停，比照 M5：（T6 結案：第 1 點：每 tick 的膜規則在 A 預載與 HOME_CHECK_WAIT 也執行（T6-3），退避期間不停（T6-4 m6 `CHECK_WAIT_MEMBRANE_STOPPED`）；第 2 點：隔離（m7b `QUARANTINE_SAME_TICK_OWNED`）、READY 提交失敗後的退避（m7、m12）、SEALED 寫入被拒待重試（T6-6 c1 `SEAL_PENDING_OWNED`）時 B 門交還一般開門、照一般門、參與者開關不算取消；第 3 點前半：只有 roll-forward 未確認時拒絕、門不變（JUnit m14）；第 4 點：`home_b_waiting_resumes_after_power_and_reentry`。不勾的原因：第 3 點後半「mint 前的其他暫時條件拒絕、門不變，之後可再按」在原件中沒有查到具名證據，見 M7 note）
  - 每 tick 的膜規則（門口有 entity、艙內有非參與者就改一般開門）在所有擁有子階段持續執行，含 A 預載與 HOME_CHECK_WAIT；退避本身不放開膜。
  - HOME 準備暫停（隔離、SEALED 寫入被拒待重試、READY 提交失敗後的退避）時不擁有門：B 門交還一般開門、攔截 PASS，暫停期間參與者開關門不算取消。
  - 只有 roll-forward 未確認時拒絕、門不變；mint 前的其他暫時條件拒絕、門不變，之後可再按。
  - 從 HOME 準備進入 B 斷電等待時，依 M5 交還一般開門；恢復供電後，原參與者走出再走進即續行。
- [ ] （v1.6 D）HOME 永久封存（ENTRY_AUTHORITY_INVALID、AUTHORITY_CORRUPT、TRANSFER_RECOVERY_REQUIRED）的產生點落地時，管理員 ERROR 的字句一併補上 v1.6 D 的解除路徑與「封存紀錄保留」。（T6 結案：三種永久封存的產生點在 T6-5（TRR）、T6-6（ENTRY_AUTHORITY_INVALID、AUTHORITY_CORRUPT）落地，管理員 ERROR 都帶 `CollapseService.PERMANENT_RELEASE_HINT`（解除路徑與「封存紀錄保留在 journal，不歸檔、不刪除」，`CollapseService.java:1142–1143`），開服另有每 instance 一則提醒（u4 去重）。ENTRY_AUTHORITY_INVALID 與 AUTHORITY_CORRUPT 的案同時比對「解除佔地」與「封存紀錄保留」（`M7HomeDoorGameTests.java:1478`、:1792）。不勾的原因：TRR 的 ERROR 只比對「解除佔地」（:1893），「封存紀錄保留」只靠同一個常數的讀碼，見 M7 note）
- [ ] （v1.6 B）GREEN：（T6 結案：下列 8 個具名 GameTest 都在 `M7HomeDoorGameTests`，名稱與本行相同（:565 一行兩案）；RED `18a410f` 8 案以指定 marker 失敗。下方 7 項變異都在 T6-4 以具名 marker 殺掉、逐位元還原（m1～m7）。後續補強：走廊期間（`CORRIDOR_DOOR_INTERCEPTED`，T6-5；T6-4 品質 M-1 指出原本空真）、SEALED 寫入被拒（`SEAL_PENDING_OWNED`，T6-6）。不勾的原因：`home_b_door_passes_outside_owned_window` 的「CLOSE 收尾中」做在 SEALED 列上，沒有分辨力（T6-4 規格 M-1）；CLOSE 已凍結、HomePassage 交出之前的窗口改由另一案 `ready_b_low_or_invalid_calls_entry_stopped` 的 `CLOSE_SAME_TICK_OWNED` 見證（T6-6 c9），不在本行所列的案內，見 M7 note）
  - `home_b_door_participant_cancels_during_check_wait`、`home_b_door_participant_cancels_during_prepare_and_passage`；
  - `home_b_door_refuses_non_participants_while_owned`；
  - `home_b_door_passes_outside_owned_window`：含走廊期間、返還中、B 斷電等待、SEALED、CLOSE 收尾中；
  - `home_b_door_interception_runs_outside_sid_guard`：走真實 bulkhead `onUse`；
  - `home_b_check_wait_outsider_teleported_in_gets_open_door`：HOME_CHECK_WAIT 中把外人傳進 sealed 的 B，下一個 tick 門改一般開門，他按門仍被拒；
  - `home_b_prepare_pause_releases_door_and_passes`：隔離或 SEALED 寫入被拒時，B 門是一般開門、照一般門，參與者開關門不取消；roll-forward 未確認時拒絕；
  - `home_b_waiting_resumes_after_power_and_reentry`：B 斷電等待中恢復供電，原參與者走出再走進即續行。

  變異，每一項都要被 killed：HOME_CHECK_WAIT 判成期間外；B 斷電等待判成期間內；B 艙內非參與者改為開門；跳過 HOME 查找；參與者改以「人在艙內」判定；退避期間停掉每 tick 的膜規則；暫停時仍擁有門。

### Task 7 追加項

- [ ] （v1.6 A）`HomeClosure.converge` 每次改 B 門之前設定 B 的 latch（所有 CloseReason）；B 分支協調與 `startHome` 檢查 latch。`formal_projection_trip_uses_real_controls` 與 `root_stop_unlocks_only_after_checkpoint` 加斷言：收尾後 B 比較器 3，玩家實際開關一次才有新 SID（落實 :385）。變異：收尾不設 B latch；B 分支不看 latch。（T7 結案：T7-1 在 `HomeClosure.converge` 的 `try {` 第一行呼叫 `OriginDoors.latchEntryRearm`（設 B latch；只查詢、不載入 chunk）；B 分支協調（latch → 3）與 `startHome` 都檢查 latch。變異「收尾不設 B latch」（M5）與「latch 改在 checkpoint 之後」（M11b）以 `B_LATCH_NOT_ON_DISK`（raw MCA 讀已存 NBT）殺，「B 分支不看 latch」（M6）以 `B_NOT_IDLE_AFTER_CLOSURE` 殺；formal（ALL_CROSSED）與 root_stop（ROOT_DISABLED）已加收尾後 B 比較器 3（`B_LATCH_MISSING`、`B_NOT_IDLE_AFTER_CLOSURE`）、窗口內沒有新 SID、親手開關一次才有新 SID（`RECLOSE_NOT_STARTED`）（T7-3）。不勾的原因：(1) M11a（latch 改在第一次改門之後、checkpoint 之前）等價存活，「每次改 B 門之前」的先後只由推導成立（設計稿第 6 節）；(2)「所有 CloseReason」只見證 ALL_CROSSED、ROOT_DISABLED、PARTICIPANT_CLOSED（`entry_closure_latches_b_until_player_recloses`、原生 `formal-home-trip`）與 v1.6 C 的原艙停止收尾，其他原因只有讀碼（同一處呼叫），見 M7 note）
- [ ] （v1.6 B、C、D）`formal-home-trip` 端到端涵蓋：真入口下 B 門的擁有期間、非參與者拒絕與提示；B 無人時收尾由 B 收尾票完成；A 永久封存（testmod 注入）停用斷電後可拆。（T7 結案：依使用者 12-01 收斂裁示第 2 條，v1.6 B、C、D 改在 EntryTrip 段以 in-process GameTest `entry_owned_door_and_unmanned_closure_and_seal_release`（T7-3）驗：B：READY 期間外人按門被拒、門仍 passable、`chamber_busy` 恰一則、不結案（`NON_PARTICIPANT_NOT_REFUSED`），參與者關門收尾（`OWNED_DOOR_NOT_CLOSED`）；C：B 無人時看到的票恰是 `CLOSE_CONVERGE`、之後 NONE（`UNMANNED_CLOSE_WITHOUT_B_TICKET`），收據（`UNMANNED_RECEIPT`）；D：注入的永久封存列在停用、斷電後解除（`SEAL_NOT_RELEASED`）、A 可拆（`SEALED_ROOT_NOT_DISMANTLED`）、封存列不變（`SEALED_ROW_CHANGED`）。原生 `formal-home-trip` 以一條正例鏈為上限，不含 B、C、D。不勾的原因：不是本行字面的 `formal-home-trip` 端到端；而且 B 的 session 來自 Trip fixture 的 journal 入口、C 的原艙停止由測試直接寫 journal，不是「真入口」（T7-3 規格 M-7），見 M7 note）

### Task 8 追加項

- [x] （v1.6 F）人工清單加 H06、H07，取得代操作授權後與 H01～H05 同輪執行。（T8 勾選：人工清單含 H06、H07；使用者選「由 Claude 代操作（建議）」之後，與 H01～H05 在同兩輪執行（H06 第 1、3 案在輪次一、第 2 案在輪次二；H07 在輪次二），全 PASS。H06 第 3 案與 H07 第 3 步實際落在通道期間（準備階段與通道開啟在同一秒），清單允許並記錄，見人工清單）
- [x] whole-branch 審查加入下方焦點 6～10。（T8 勾選：規格席逐一對照焦點 1～10，品質席依同一焦點清單審查，兩席 C0／I0。焦點 7 的「忽略 rollForwardPending」只由 JUnit 殺（規格 M-2）、焦點 6 子情境沒有具名測試（規格 M-3），記入技術債表，見 M7 note）

### 審查焦點追加

6. latch 必須在系統改門觸發的刷新之前設定；玩家親手關門與系統排入的關門交錯時，最終狀態仍可解釋。由 T4A `prepare_participant_close_requires_player_reclose_windows` 與變異「排入關門之後才上鎖」驗。
7. 永久封存解除只在全列已 checked 時放行，而且不改寫封存列。由 T4A `retryable_or_unchecked_seal_never_released` 與變異「忽略 rollForwardPending」「解除時改寫封存列」驗。
8. B 收尾票與 A 票同 XZ、不同 world 時不去重。由 T4B `entryAndRootSameXzDifferentWorldCountSeparately` 驗。
9. 解除並原地重建之後，舊封存列不得以原艙座標取得新艙的門權威，也不得替新艙代關門。由 T4A `rebuilt_chamber_door_ignores_released_seal_after_restart_reapply`、`rebuilt_chamber_prepare_participant_close_still_cancels_windows` 與座標核對的兩個變異驗。
10. B 擁有期間不得困人：每 tick 的膜規則在 HOME_CHECK_WAIT 也執行，PREPARE 暫停時交還一般開門。由 T6 `home_b_check_wait_outsider_teleported_in_gets_open_door`、`home_b_prepare_pause_releases_door_and_passes` 與對應變異驗。

### 驗收索引追加

| 規格 | 可驗條件與 owning task |
| --- | --- |
| V12 | T4A M6 兩類取消、斷電再供電與系統改門不解鎖、NBT；T6 HOME 到 A；T7 B 收尾與 B 啟動。 |
| V13 | T6 擁有期間、參與者取消、非參與者拒絕、每 tick 膜規則、暫停交還、B 斷電等待照一般門與續行；T7 真入口。 |
| V14 | T4B 有界票、world＋chunk 計量、重啟原生列。 |
| V15 | T4A 舊列四種與 HOME 三種永久封存解除、判定的純函式 JUnit、原地重建的座標權威；T7 端到端。 |
| H06–H07 | T8 同名兩列逐項採計。 |



## 2026-11-20 T5-0 Codex 接手補記（controller技術決定，非新使用者裁示）

- 完成原Step0剩項再T5本體。B2b5-M1採owning scripts/verification/m7-ci-gametest.ps1，明確納入清單；支持普通@Test修飾詞、其餘無可靠exact模型的動態宣告具名拒絕，補class層正負例，不默默漏類、不另建平行JUnit scanner。第9純onEntryStopped API例留T6真caller/guard；真stop/RESTART_VERIFY真重啟新列/Ubuntu relatch mutation明列未驗，不自增原生表。
- 交接CI44480505340原FAIL保留；budget案責任分區如M7note現行節：不改400/300/200或600/90，只見同SID合時正式CLOSE_CONVERGE後fixture助B ready；所有budget/票/door/busy/receipt原斷言及獨立native cold-B兩路徑保。僅該失敗案健康settled checked CLOSE ownedSID可test-only重置退避後由正式owner清理，原錯仍丟；交獨立review核有無缺口，不預壓finding。
- T5-0整體review BASE c533193，含原b0ea0f8/c749739未審批次；第三批具名RED→GREEN→各mutation逐位元還原→新pin必要focused兩輪，一席C/I0後完整holder自然ENDALL0與逐項採計，再push/同SHA requiredCI/結案docs一席。不自放寬門檻，既有source未涉的證據不盲重跑。spec v1.6與第8行pin未動，既有被引用行號不位移。

## 2026-11-24 T5 切片與追加（controller）

本節全部是 controller 的決定，不是使用者裁示；「Windows 優先」一項的依據是使用者 2026-11-24 的指示，落實方式是 controller 的決定。來源是 M7 SDD 的 `t5-slice-plan.md`（只讀規劃員的方案，檔尾是 controller 的採用決定）與 `user-windows-first-ruling-20261124.md`；T5-0 的結案紀錄見 M7 note「最新：T5-0 結案（2026-11-24）」節。記號同上方「檔案責任圖」（`S/`＝`scripts/verification/`）。本節不勾、也不改上方任何一行；T5-0（T5 Step 0）沒有專屬核取框，:548 屬 T5-5。

### T5 切片與對應的既有核取行

順序 T5-1 → T5-2 → T5-3 → T5-4 → T5-5。完整 run-all 只在 T5-5 之後跑一次，中間各段做 focused、審查與 push CI。換頁排在選門之前，因為 `same_key_new_generation_or_player_never_selects` 需要 HOME remap 產生的新 generation。

| 段 | 名稱 | 對應的既有核取行（括號內是該行屬於本段的部分） |
| --- | --- | --- |
| T5-1 | HOME 門模型與單門幾何（純函式與資源） | :313（`home_station_one_has_25_cells_in_four_orientations`）、:319（幾何 builder 的 HOME 模式、`home_marker`、`MembraneStateTest` 全狀態 oracle）、:325（四朝向 25∩入口 25=0）、:329（變異 station1→0） |
| T5-2 | HOME 入場與未選定返 B | :315 全部；:317（startup restore 除外）；:313（`cancel_or_restart_returns_to_b` 的取消部分）；:323 末句（未選 RETURNING 走無歷史 checked remove）；:325（`MeasuredWorldSaveCheckpoint.ready/save(MinecraftServer,HomeSessionRecord)`、離線 JOIN 僅回 B）；:547（`startHome` 的 latch）；:308 的產出 `startHome`、`finishHomeReturn` |
| T5-3 | HOME 換頁與容量 pending | :319（remap／頁面伸展同一 HOME mode）；:325（`formal_tick_capacity_pending_preserves_home_mapping`、換頁無第二扇、正式 remap 時舊候選 append 嘗試侵占新舊 lease 預留） |
| T5-4 | 唯一 HOME 選擇與保留式返 B | :321；:323（末句除外）；:313（`same_key_new_generation_or_player_never_selects`）；:319（refreshCandidates／interaction 同一 HOME mode、一般門不產生候選）；:325（真互動成功、A SOURCE fast path 與舊 profile 仍可選、延遲中各種變更零 selection、兩人同 tick、A 停用前後只回 B）；:548 需要的 COLLAPSING 返還引擎（開服重驗在 T5-5） |
| T5-5 | 開服接手、corridor-recovery 原生鏈、完整回歸與 T5 結案 | :317（startup restore）；:327；:325（未選重啟僅回 B）；:313（`cancel_or_restart_returns_to_b` 的 restart 部分）；:548（T5 Step 0 第 6 點）；:331 |

- 規劃員方案以「:313 第二項／第三項」稱呼後兩個 RED；上表直接寫案名，以免和 :313 的文字順序混淆。
- :319 的「overlay 同一 HOME mode」在方案沒有分到哪一段：由 T5-1 Step 0 確認歸屬（幾何 overlay 屬 T5-1，若涉 Space 接線則交 T5-2）。

### C8 擴檔（:302、:304 沒有列的檔）

- T5-2：`P/chamber/ChamberActivationService.java`（B 資格預覽；controller 採用「優先不改既有方法、保持拒絕 PROJECTION，新 API 以加法實作」，位置由 T5-2 implementer 依讀碼決定並記錄）、`P/persistence/MeasuredRecoveryPhase.java`、`G/mixin/MeasuredCheckpointFaultMixin.java` 與 `G/mixin/SessionTransferFaultMixin.java`（新增 overload 時，同一個 commit 補完整 descriptor）、`src/testmod/java/dev/quantumchamber/persistence/M7CapacityFixture.java`。
- T5-3：`src/testmod/java/dev/quantumchamber/persistence/M7CapacityFixture.java`（容忍一列活的 HOME 列並計入 padding）。
- T5-4：`P/persistence/MeasuredRecoveryPhase.java`；hook 安裝點（`P/collapse/CollapseService.java` 或 `P/collapse/HomeRootFence.java`）；注入用的 `G/mixin/*` 與 `src/testmod/resources/quantumchamber-test.mixins.json`。
- T5-5：`G/M7HomeClosurePhases.java`（`rows()`）；視需要 `G/mixin/M7HomeCorridorWindowMixin.java` 與 `src/testmod/resources/quantumchamber-test.mixins.json`；`S/run-all.ps1`、`.github/workflows/build.yml`、`S/README.md`（原生列數、phase 數與 CI 分片）。

### C9 追加 mutation（:329、:547 以外）

- T5-1：marker=true 的 variant 指回舊模型。
- T5-2：`finishHomeReturn` 之前省略 checkpoint；`unsupportedReason` 移到 claim 之後（以 Windows 模擬版殺）。
- T5-3：HOME 容量拒絕改送 RETURNING，或不撤回多保留的 slot。
- T5-4：選門後不釋放 SELECT_CHECK 票。
- T5-5：attach 對 HOME 列不取 B 來源票（或取在 Root 世界）；attach 把 HOME MEASURED 轉成 RETURNING。

### C1～C7、C10～C13、X1、X2、U1、U2

- C10：T5 Step 0 第 7 點（B2a-M3）、第 8 點（Phase A M6）、第 9 點（同 SID guard、`onEntryStopped`）交 T6。
- C11：`startHome` 的檢查順序是 latch → `PlayerCheckpointStore.unsupportedReason` → claim；兩者都在任何 claim、ticket、reservation 或 ARMING 之前（:317、:547）。
- X1：spec §6 :186 的 RETURNING checkpoint 只對 HOME 實作。
- X2：T5 不新增玩家可見文字（訊息 key 屬 T7）。
- C1：RED commit 只加 no-op 腳手架或 stub（例如 T5-1 的 `M7HomeDoorLayoutTest`、T5-2 的 `startHome` 回 REJECTED），以取得具名 RED。
- C2：見上方 C8 的 T5-2 第一項。
- C3：`finishHomeReturn` 的守門採一次性 proof（比照 `HomeClosureProof`）；public `terminateHome` 是否收窄，由 T5-2 implementer 評估並列入審查。
- C4：未選定的取消入口沿用 gateway 的 `returnToOrigin`。
- C5：非同步 START_CHECK 的回傳與續行，由 T5-2 implementer 設計並記錄。
- C6：root 票的注入用 testmod mixin。
- C7：原生列的組成與 CI 結構到 T5-5 再定。
- C12：T5 的返還引擎涵蓋 COLLAPSING（與 MEASURED 同路徑，開服重驗在 T5-5）。
- C13：HOME 以加法分支實作。
- U1：M7Runtime 上限 600 秒；T5-2 之後實量本機與 CI 的 M7 gate 耗時，超過約 450 秒先報使用者，不自行放寬。
- U2（T5 新案的止損計數）見 M7 note 上述結案節「計數」。
- 原件：SDD `t5-slice-plan.md`，SHA-256 `A2B7575DE2EA374498CA4166A4D9477301A9C0A7A6C4FC61F47B118111C8A8E2`。

### Windows 優先（依使用者 2026-11-24 指示；落實方式是 controller 的決定）

- 使用者原話與 controller 執行說明見 M7 note 上述結案節「止損與使用者裁示」第 5 點與 SDD 原文檔。
- Task 5～8 中要求 Ubuntu 證據的項目（:317 的 Ubuntu 拒絕前後零副作用、:395 的兩平台各自 M7 全 GameTest 與 Ubuntu `formal_projection_checkpoint_unavailable_has_no_side_effects`、:397 與 :408 的兩平台 JUnit／GameTest），改以 Windows 上的模擬驗證（例如 `CheckpointPlatformFault`），Ubuntu 只照錄；結案 docs 標「Ubuntu 未採計（暫停雙平台驗證）」。
- 不新增 Ubuntu 專屬的測試案例；既有 Ubuntu 案照留、照跑、不擋。CI 的結案判定逐 job 看 Windows 各 job。
- M7 結束前是否補一次雙平台驗證，之後另問使用者。

### T5-1、T5-2 的追加（controller，2026-11-24）

本小節是 controller 的決定，或 controller 採用的 implementer 設計與審查判定，都不是使用者裁示。兩段的結案紀錄見 M7 note「最新：T5-1、T5-2 結案（2026-11-24）」節。

- 核取框：T5 各段共用上方 Task 5 的核取行。T5-5 的完整回歸與同 SHA CI 完成之前，不勾任何一行，連完全屬於 T5-2 的 :315 也不勾。
- :308 產出的實際簽章是 `SessionRecoveryState.finishHomeReturn(MinecraftServer,HomeSessionRecord,CorridorPageManager.HomeReturnProof)`（C3）。proof 只能由 `CorridorPageManager` 在同一個 tick 內「全員已返還、走廊清空、HOME checkpoint 成功」之後建立，用一次即失效。public `terminateHome(MinecraftServer,HomeSessionRecord)` 收窄為一律拒絕，否則外部可以跳過 HOME checkpoint 移除列。（已過時：T5-4 Step 0 `238ade6` 已移除這個 public overload，package-private 本體保留給 `SessionRecoveryState` 內部、JUnit 與 `M7CapacityFixture`；T5-4 Step 0 審查 M-6。）
- C2 的落點：`ChamberActivationService` 以加法新增 `evaluateEntryReadiness`、`entryPowered`；既有 `evaluateReadiness` 不變，仍拒絕 PROJECTION。
- C6 的實際做法：T5-2 沒有新增 testmod mixin（`quantumchamber-test.mixins.json` 不在授權清單），改用既有注入點加 testmod 反射。宇宙 lifecycle 的 `ready` 與 gateway 的 `checkpointWarning` 由 hooks 還原；玩家恢復 marker 由 fix1 補上冪等的還原 hook；原艙票的 `backend` 隨 lease 關閉失效，不另還原。
- 未確認 ARMING 的第一次核對排在 200 tick 退避之後，不在失敗的同一個 tick 補寫。照現狀採用，代價是 B 多佔約 10 秒，屬 fail-closed。延後的理由只是讓測試觀察得到持鎖，沒有安全上的好處（規格審查 M-1）。已知偶發窗口：`unchecked_home_arming_keeps_chamber_busy_until_converged` 的 40 tick hold 期間，若有其他 journal 寫出（例如 autosave，或其他 owner 的 checked flush），殘留會被合法地提前收斂，該案可能以 `UNCHECKED_ARMING_RELEASED` 偶發失敗。
- 其他設計：
  - `HomeRuntime` 是 `SuperpositionSessionManager` 的巢狀新型別，不改 `SuperpositionSession.initial` 的型別（implementer 設計，經規格審查接受）。
  - HOME Space 的 `origin` 欄位放 Root（A）的權威，只用來取 chamber UUID 與朝向；入場與返還的世界一律取 `entry`。T5-3、T5-4 讀 `space.origin` 時要注意（implementer 設計，經規格審查接受）。
  - `commitHomeInitial` 保留 legacy `commitInitial` 在 SUPERPOSITION 之後再做一輪 cohort 核對與 checkpoint（implementer 設計，經規格審查接受）。
  - fix1 不另加「釋放 HOLD 票、真的讓 B 卸載」的案，改以來源票數的直接斷言加 mutation 驗證，避免增加冷載與耗時風險（controller 決定）。
- legacy 方法本體：規格審查判定只加了 HOME 分派或做等價改寫，依 T5 切片方案 §5 不另跑 `m4-recovery-probe.ps1`、`m5-collapse-probe.ps1`，由 T5-5 的完整回歸涵蓋。
- 審查 Minor、觀察與交接事項的分配（括號是來源）：
  - T5-3 Step 0：
    - `continueHomeStarts` 的例外若發生在 reservation 或 checked ARMING 之後，沒有收斂者（品質 M-1）。
    - 全員已返還之後 B 不再是 exact live 時，收尾的 `ready()` 每個 tick 記一則 ERROR＋stack，沒有去重（品質 M-2）。
    - ROLL_FORWARD_PENDING 沒有記 journal 退避，同一個 tick 會再寫一次（品質 M-8）。
    - `startHome` 的 Javadoc「REJECTED 時沒有任何副作用」不精確（品質 M-9）。
    - HOME 的 tick 段沒有例外隔離（品質 M-10）。
    - （可選）unchecked 案收斂後補 `assertNoSourceTicket`（品質 fix1 複審）。
  - T5-3 本體：`tickHome` 沒有 `retiring`／`tickRetirement`，`prepareRemap` 仍呼叫 legacy `durable()`（T5-2 交接）。
  - T5-4 Step 0：
    - 返還進度與未選定移除包進 session operation guard（spec §9.1），並補「guard 被占時不寫」的負控（規格 M-2）。
    - proof 守門的負向殺手、移除恆拒的 public overload、改寫 `M7HomeAuthorityGameTests:282` 的斷言；選做：proof 綁定建立時的 tick（規格 M-3、品質 M-6）。
    - HOME 門 key 的兩處寫死：`HomeSessionRecord.java:80`、`HomeJournalBudget.java:70`（T5-1 審查 M-2）。
  - T5-4：
    - HOME checkpoint overload 對 MEASURED／COLLAPSING 補測（規格 M-4）。
    - 「不消耗 entropy／discovery」的直接斷言（規格 M-7）。
    - `candidateDoor`／`CandidateDoorInteraction` 排除 HOME、`onUse` 先問 HOME hook。目前 `candidateDoor` 仍定位 HOME 門格，靠 `candidateSelectionRecord` 的守門擋下（T5-1 審查 M-1 的 T5-4 部分、T5-2 交接）。
    - 走廊內死亡的重生落點（品質觀察）。
  - T5-5：
    - 開服後的 HOME 列沒有 runtime 也沒有 space（attach 不重建），`recoverHomeRows` 會略過。沒有 runtime 的收尾要 ack `completedReleases`：上限 64，不 ack 的話 64 趟後 `release()` 會丟例外（T5-2 交接、規格交接備註；後果見 SDD `t5-slice-plan.md` 第 1 節第 3 點）。
    - 未確認 ARMING 的 QUARANTINED 路徑（`admitHome` CAS 不符）與寫出前被拒的路徑，沒有專屬案例（T5-2 交接）。
  - T6：B 永久無效時，未選定 RETURNING 的出口（spec §9.2 托管）（品質觀察）。
  - T7：
    - STAGING 期間經 B 取消只能等 200 tick 逾時（品質觀察）。
    - START_CHECK 逾時後的重試節奏（規格交接備註）。
    - 建人工清單時，列入下方 T8 的 client log 檢查。
  - T8：
    - 人工 smoke（H05）執行時，檢查 client 進 HOME 走廊時 log 沒有 `Missing model`／`Unable to load model`（T5-1 審查 M-4）。
    - 整合文件（發行說明）寫明 client 與 server 須同版，因為 bulkhead 的 state 數由 10 變 20（T5-1 審查 M-4）。
    - `prepareHome` 在取得走廊票之前失敗時，艙會永久 BUSY，與 legacy 同構（品質 M-3）。
    - HOME 與 legacy 平行重複程式的整理；`failHome` 的 WARN「HOME 入場交易保留 RETURNING」也用在 SUPERPOSITION 失敗與斷線，要依階段分開，注意測試依賴這個字串（品質 M-11）。
- T5-1 legacy 逐格 hash 基準的出處：在未改 production 的 `a1468c3` 放暫時探針 `T51LegacyHashProbeTest`（不提交），以 `gates.ps1 -Mode M6JUnit` 印出 8 個 digest（四朝向 × 兩種語意），寫成 `J/corridor/M7HomeDoorLayoutTest.java` 的常數。探針原始碼 SHA-256 `dd14548e072e908d4b38ef756cb2a6603ec129aef0441cfb60bafcac9b39c949`，在 SDD root `t5-1-legacy-hash-probe-9f7f8e16`；SDD 是 gitignored，工作樹退役時會一起刪除。

### T5-3 的追加（2026-11-25）

本小節只有加引號的使用者選項標籤是使用者裁示（題目與選項說明原文見 M7 note「最新：T5-3 結案（2026-11-25）」節「使用者裁示」）；其餘都是 controller 的決定，或 controller 採用的 implementer 設計、原文檔的 controller 執行說明與審查判定，各項標明出處。下文「T5-2 品質 M-x」指 T5-2 的品質審查，「品質 M-x」「規格 M-x」不加前綴時指 T5-3 的審查。T5-3 的結案紀錄見 M7 note 同一節。

- 核取框：照 T5-1、T5-2 的做法，T5-5 之前不勾。
- :325 的「接近 16 MiB 的合法混合 journal」照字面觸發不了容量拒絕。未選定的 HOME 列，`HomeJournalBudget.peaks` 一律以 64 筆合成租約計上界；每筆租約的計量是固定成本，聯集寫入時實際量與剩餘預留同增同減，總量不變；allocator 上限也是 64。所以合法 journal 下，未選定列的換頁不會被預留拒絕。
  - 測試改為（implementer 設計，controller 依 C6 接受）：先以合法 admission 放入恰在 16 MiB 邊界的壓力列，再以 testmod 反射在記憶體加大 4096 bytes，觸發 spec §5.1「共享預留不符」的防禦分支（C6）。磁碟不變，窗口內若有寫出會丟錯，收尾還原。
  - 規格審查已獨立驗證上述主張並接受這個做法。
- 容量 pending 只涵蓋 journal 預留；slot、頁或 pin 不足，仍照 legacy 送 RETURNING（規格 M-3）。
- 換頁案的修法：使用者 2026-11-25 選「測試先生成走廊 chunk（建議）」。
  - 落實方式（派工與 implementer 的設計，不是使用者原文）：三個換頁案在新舊租約聯集 checked 之後，以 `getChunk` 同步生成新租約外擴 2 圈的走廊 chunk；換頁等待維持 600 tick；換頁仍由正式 reposition tick 完成，不直接呼叫 remap API。
  - 原因：新租約要等周邊 5×5 chunk 都 FULL 才算 entity ticking，負載下全新位置的周邊 chunk 生成慢。targeted 單跑時 30～60 tick 完成；開發輪 dev6 的單案實驗（兩趟玩家同時在走廊、等待暫時放寬到 2400 tick）約 989 tick 才完成；整批 focused 只知道 600 tick 內沒完成，沒有量到完成時間。
- 換頁退休的寫出未確認（ROLL_FORWARD_PENDING）時，保留舊 slot、交故障路徑整組回 B，原因字串寫實際原因（品質 I-1，controller 決定採審查提出的甲案）。理由：legacy `tickRetirement` 移除未 durable 時也是丟例外走故障路徑；同一段 `prepareHomeRemap` 的聯集寫出未確認也是回 B；使用者 2026-10-21 對 AccessDenied 的裁示是維持 fail-closed／退避。之後確認時，由 `settleConfirmedHomeRetirement` 補做原生釋放。
- 換頁的聯集寫出與退休寫出未確認時，記一次 journal 退避，同一個 tick 不再重寫（品質 M-7）；共用點在 `SessionRecoveryManager.retryHomeRollForward`，legacy RETRY_FLUSH 不變。
- Step 0 的兩個選擇（implementer 設計，經規格審查接受）：
  - T5-2 品質 M-2 選「`tickHomeRelease` 在 `ready` 之前先核 exact B」，不選依原因去重。B 暫時不是 exact live 屬 spec §9.2 的托管等待，不是故障。
  - T5-2 品質 M-10 的 RED 沒有執行。讀 bytecode 確認，例外丟出 `END_SERVER_TICK` 時原版 `runServer` 會建 crash report 並停服，RED 只會讓整台 GameTest server 停掉、沒有具名 marker；改以讀碼論證，加上 GREEN 案 `home_tick_exception_is_isolated_and_warned_once`。
- M7 Main 的 GameTest 拆段：使用者 2026-11-25 選「拆成兩段（建議）」。下列子項不是使用者原文，各自標明出處：
  - 分配（implementer 設計，controller 接受；與使用者選項說明裡的範例不同）：寫在 `m7-inventory.json`（schema 5）的 `gametestSegments`。Main＝Spike、Closure、EntryTicket 三類的 GameTest，加上全部非規模 JUnit 與兩個 JAR；Corridor＝Corridor、Authority、Rearm、SealRelease 四類的 GameTest。走廊類別之後會持續加案，所以只配較輕的類別；它全是 `_windows` 案例，單獨成段在 Ubuntu 會選到 0 案。
  - 每段各自一次 Gradle 呼叫、各自 600 秒（使用者選項說明）；各自的 OutputRoot（implementer 實作）；idle 90 秒不變，各自做 exact 集合、隔離與 SelfTest，不得弱化（原文檔的 controller 執行說明第 1、4 點）。
  - 範圍：`src/main` 不改；改了驗證腳本、CI 設定、清單、README，以及 testmod 的 `M4LegacyGameTestFilterMixin.java`（在 JVM 內依段篩選類別）與 `build.gradle` 的 `gameTestM7` 區塊（傳段名屬性）。後兩檔是 controller 在派工中授權的。
  - U1 改為逐段計算（使用者選項說明「約 450 秒回報線改成逐段計算」）：任一段的 Windows CI 步驟超過約 450 秒，先報使用者（沿用 U1 原規則）。
  - CI 的段名寫死在 step 裡；加段、改名或改順序時，要同時新增該段的執行、驗證、上傳 step，並更新 Main 驗證 step 開頭的 `M7_CI_SEGMENT_SET` 守門（拆段審查 I1 的修正）。
  - `m7-ci-gametest.ps1` 的 `-Segment` 沒有預設值，不給就以 `M7_SEGMENT_REQUIRED` 失敗（implementer 設計）。controller 的 SDD 驅動要跟著改：舊的 focused 驅動遇到缺段名時只印 `M7_GATE_THREW=` 就繼續跑，結果不能讀成 PASS，要改用 `gates.ps1 -Mode M7GameTest` 或逐段呼叫；計時驅動只看 `<gate>/m7`，要加上 `m7-corridor`；完整回歸的 26 項採計改為兩段加總（拆段審查對報告第 2 點的建議）。
- C13：規格審查逐處核對 legacy 方法本體，只有加法分派與等價改寫，m4-recovery／m5-collapse probe 留 T5-5 的完整回歸；CI 不涵蓋這兩條鏈，T5-5 要列為必要門檻。
- 審查 Minor、觀察與交接事項的分配（括號是來源）：
  - T5-4 Step 0：
    - `tickHomeRetirement` 清租約的寫入不在 session operation guard 內（spec §9.1），併入既有的 guard 項（規格 M-2）。
    - reserve 案的斷言訊息「16 MiB 邊界上完成」說得太滿（規格 M-4）。
    - `prepareHomeRemap` 的 `catch (CapacityExceeded)` 沒有比照 legacy 先核對已撤回，目前不可觸發（品質 M-1）。
    - 容量 pending 每 tick 重試、每次整份量測，沒有退避；INFO 去重鍵在 pending 段結束時不清（品質 M-2；也可交 T8）。
    - 「CLOSE 空間不變」的斷言在列相等之後恆真，沒有量到共享預留（品質 M-4）。
    - M-10 的測試沒有觀察「本 tick 其餘段照常」；隔離粒度是整段（品質 M-5）。
    - `settleFailedHomeStart` 的分支 1 是死碼、分支 2 沒有測試，fixture 的 Javadoc 與實作不符（品質 M-6 的測試與文件部分）。
    - 失敗路徑的 RETURNING 殘留讓後續對殘留敏感的案以 `PRIOR_TEST_RESIDUE` 連坐（品質 M-8 第 2 點）；fix2 的 `settleOnFailure()` 只用在兩個新案，延後斷開最多 1200 tick 的副作用（operator 不斷開、static `WAITING` 停服不清、另三個換頁案未套用）一併處理（品質 fix2 複審 N-2）。
    - 驅動與證據整理：default 子集驅動讀錯 XML、JUnit gate 的 `result-build/` 留著過期 GameTest XML（規格 M-6）。
    - 拆段一席審查 M2～M7、M9：ci-rule-check 的 M7 fixture 只逐字執行 Main 的 step；mixin 的 `M7_SEGMENT_CLASS_MISMATCH` 永遠不會觸發；run-all summary 缺段 root 時錯因不具名；Corridor 的 `result-build` 夾帶 Main 的 JUnit XML 與 JAR；drop／wrong-scope 反例固定改第一個 testcase；兩段共用結果 XML 卻沒有 `fresh=false` 反例；Main 的 summary 沒有核對欄位集合。
    - `M7_CI_SEGMENT_SET` 只比對清單與固定字串，沒有比對 CI 實際有哪些 step；刪掉 Corridor 的 step、或加段時連守門字串一起改卻忘了加 step，CI 仍會是綠的。可選修法：最後加一個 `!cancelled()` 的 step，依清單逐段以 `-VerifyOnly` 重驗各段 root（拆段 fix1 複審新 Minor）。
  - T5-4：
    - 舊實例退休完成之前，還有一扇同一個 DoorKey 的 HOME 門；`candidateDoor` 會定位到它。要補「點退休中的舊門不會選定」，選門以 current mapping 與 generation 判定（規格 M-5、T5-3 報告）。
    - 選門若落在舊租約清除完成前、或新實例建造期間，退休與 remap 都會因 `homeRemappable` 為假而永久停住，T5-4 要定案（品質 M-8 第 1 點）。
    - 選門之後的換頁目前一律不做（predicate 要求未選定，`retire` 拒絕已選定的 HOME）。
  - T5-5：
    - 開服接手時 HOME space 的 `retiring` 與未確認的退休，要由 settle 的邏輯對齊，或在 attach 時以 checked 列重建（T5-3 報告）。
    - 「checked ARMING 但沒有 runtime」的保守退路歸入 `homeAbandons`，但 `finishHomeAbandoned` 在 `homeResidue` 為真時一律略過，對 checked 列永遠不收斂，艙會 BUSY 到重啟；收斂交 attach 一併處理（品質 M-6 的 attach 收斂部分）。
    - 退休寫出確認之後、下一個 CPM tick 的 settle 之前，`homeDurable` 暫時不符；甲之下這段時間沒有讀者，T5-4 選門或 T5-5 開服接手若新增讀者要一併考慮（規格 M-1）。
    - 完整回歸的採計改為 Main＋Corridor 兩段加總，並核對聯集（Windows 77、Ubuntu 53）。（已過時：T5-4 加第三段 Select 之後是三段加總；T5-4 fix1 之後 Windows 98（Main 36、Corridor 37、Select 25）、Ubuntu 54（35、13、6），以 `m7-inventory.json` 的 `gametestSegments` 為準；T5-4 Step 0 審查 M-6。）
  - T8（發行說明的已知限制，或文件整理）：
    - journal 有其他 SID 的未確認寫入時，HOME 換頁與退休會整組回 B，與 legacy 一致（品質 M-3）。
    - M-7 只約束 `retryHomeRollForward`；同一個 tick 較早執行的 legacy RETRY_FLUSH，或另一個 SID 的 `retryHomeReturning`，仍可能多寫一次（品質 fix2 複審 N-1）。
    - 負載下全新 slot 的換頁可能要約 1000 tick 才完成，玩家在頁邊界會等；這是走廊世界的 chunk 載入特性，legacy 相同（T5-3 報告）。
    - 其他 owner（例如 `HomeRootFence`）在未選定的 SUPERPOSITION 列寫出未確認時，gateway 仍以 Buff 失效的字串回 B；與 T5-2 品質 M-11 的訊息整理一起處理（T5-3 fix2 報告）。
  - 流程：會暫改 tracked 檔的負向控制，改在 gitignored 目錄下的拋棄式 clone 或 worktree 執行（拆段審查 M8）。

### T5-4 的追加（2026-11-25～26，T5-4 已依段落結案；T5 已結案）

本小節只有「使用者選」之後加引號的選項標籤是使用者裁示（選項說明原文見 M7 note「最新：T5-4 進行中，暫停等使用者裁示（2026-11-25）」節，題目原文見該節所列的 SDD 原文檔）；其餘是 controller 的決定，或 controller 採用的 implementer 設計與審查判定，各項標明出處。T5-4 尚未完成，本小節之後會再補。

- 核取框：照 T5-1～T5-3 的做法，T5-5 之前不勾。
- 設計稿：S `t5-4-design.md`（implementer），controller 核可。
- 點門時機：使用者選「新走廊建造中不受理（建議）」，即設計稿的方案 A'。落實（implementer 設計）：選門前置要求該 space 沒有 pending 建造與 batch；退休中照常可選，但只認 current mapping 與 epoch 的門；選定之後不再建造、不再退休，由選定後的清理一次清掉含退休中舊實例在內的全部 lease。
- 退休中的舊門（T5-3 規格 M-5）：只認 current；點舊門會消耗互動，但不取票、不選定（implementer 設計）。
- 第三段：使用者選「加第三段（建議）」。落實（controller 的執行說明）：T5-4 的新 class `M7HomeSelectGameTests` 將成為第三段；清單、CI 三個 step、`M7_CI_SEGMENT_SET` 守門與 SelfTest 反例比照拆兩段的標準，獨立一筆 commit（B+C）；這筆 commit 的審查要逐段核對 CI 的執行、驗證、上傳 step 都存在。目前 RED 暫列 Main 段，尚未加段。
- 走廊死亡：使用者選「照原版，記為已知行為（建議）」。落實（controller 的執行說明）：T5-4 補一案，驗證走廊內死亡後最終回到 exact B、Returned 正確；重生點（先到主世界 spawn 或床，再被送回 B）與走廊掉落物在清理時消失，列入 T8 發行說明的已知行為。（已更正：掉落物實際會被返還引擎送回 B 艙內，重生落點與占用的實際行為見下方「2026-11-26：T5-4 結案（controller）」段的 T8 項；使用者 2026-11-26 已在更正後的前提下選「維持現行行為（建議）」。）
- 設計稿第 8 節第 4～8 項由 controller 採用：選門請求放在 SSM 的 `HomeRuntime`；B 封艙用 `ChamberDetector.validate` 的 valid＋sealed；互動距離用原版 `canInteractWithBlockAt(pos,1.0)`；選定後 B 的 `returnToEntry` 維持不動（選定後的 B 端操作屬 T6）；DORMANT 時釋放 HOME runtime 與 B 來源票（比照 legacy，T6 準備時重新取得）。
- Step 0 的替代做法（implementer 設計，經 Step 0 審查接受）：容量退避用 20→1200 tick，不沿用 journal 的 200→12000（玩家停在頁邊界等，照 journal 上限，容量恢復後最多還要再等約 10 分鐘）；T5-3 品質 M-5 的隔離粒度維持整段（production 建得出的 runtime 每次狀態轉換最多丟一次例外）。
- 改派（controller 決定；Step 0 審查 M-5 指出這些項目在 Step 0 簡報沒有人負責）：拆段一席審查的 M2～M7、M9、拆段 fix1 複審新 Minor，以及 T5-3 規格 M-6（驅動與證據整理），原寫在 T5-3 小節的 T5-4 Step 0，全部改交 T5-5。
  - 理由：大多是腳本、CI 與 README 的整理（另有 testmod 的 `M4LegacyGameTestFilterMixin` 一處死檢查），T5-5 本來就要改這些腳本；也避免與 T5-4 的 GameTest 在同一工作樹並行。
  - T5-5 簡報要逐檔授權：`scripts/verification/{m7-ci-gametest,ci-rule-check,run-all,gates}.ps1`、`scripts/verification/README.md`、`.github/workflows/build.yml`、`src/testmod/java/dev/quantumchamber/gametest/mixin/M4LegacyGameTestFilterMixin.java`，以及 SDD 驅動。
  - 交集提醒：T5-4 剩下的 default 子集不要沿用 T5-3 那支會撿到 `prior-build/` 舊 XML 的驅動，要明確讀本次 `result-build/` 或 gate 的 `scope.json` 指定的 XML。
- Step 0 審查 Minor 的分配（括號是來源；Step 0 審查 C0／I0／M8）：
  - T5-4 本體：`sharedReserveHolds` 補「量得到不成立」的斷言（M-2）；非換頁的 HomeEntry 案失敗時的永久殘留（M-4，implementer 選擇比照換頁案的延後斷開，並改成 `HomeEntry` 的預設）；`finishHomeReturn` 拒絕已選定列與 CLOSE 列的具名殺手（M-8）。
  - T8：走回原頁時連退避一起清掉，玩家在頁邊界來回時每次越界都整份量測並記一則 INFO（M-3）。
  - T5-4 結案 docs：README :905–913 的段案數、plan :676 對 `terminateHome` 的描述、plan :765 的 77／53 已過時（M-6）。
  - 只改 SDD：mutation 彙總的 root 欄位被路徑空白截斷、報告的 JUnit 範圍與驅動敘述（M-1、M-7），implementer 已更正。
- T5-3 規格 M-1 的窗口（退休寫出確認之後、下一個 CPM tick 的 settle 之前 `homeDurable` 暫時不符）：選門重驗會讀 `homeDurable`，窗口內丟例外即釋票、拒絕（fail-closed），玩家重點一次即可；列為已知（implementer 設計稿 §2.3，controller 採用）。
- M-8 的 CLOSE 列殺手（controller 決定）：若能用既有 `M7HomeReceiptWindowMixin` 停在「收據已發布、熱列還在」的窗口就做；不能就以讀碼論證記為已知缺口，不新增 mixin。「選定列拿有效 proof 也被拒」與拿掉 Unselected 守門等價（合法的選定列不會是 RETURNING），記錄即可。
- 2026-11-26 狀態（controller）：本體 GREEN `5be0a35` 與第三段 `25e5038` 已在本機 commit，本機驗證通過；兩席審查未過（規格 C0／I3／M9、品質 C0／I2／M12），下一步是 fix round，接手入口 `docs/handoffs/2026-11-26-m7-t5-4-fix-handoff.md`。以下 implementer 決定待 fix round 後由 controller 在結案 docs 正式記為採用或修正：Authority 類別移到 Select 段（規格審查判定理由成立）；`settleOnFailure` 預設為真；選定列結案移除後釋放 runtime（品質 I-2 指出缺口）；返還引擎跳過死亡中玩家（production 改動，規格 M-3）；`HomeDoorInteraction` 例外一律回 FAIL。

#### 2026-11-26：T5-4 結案（controller）

本段只有加引號的使用者選項標籤與使用者原話是使用者裁示；其餘都是 controller 的決定，或 controller 採用的 implementer 設計與審查判定，各項標明出處。事實紀錄見 M7 note「最新：T5-4 結案（2026-11-26）」節。T5-4 以同 SHA CI run `45767504067`（head `f8ee0bf`）completed／success、Windows 各 job 全 success 依段落結案；Task 5 的核取框仍等 T5-5 結案才勾。

- 核取框：照舊，T5-5 之前不勾。
- fix1 的範圍（controller 在 fix1 簡報 S `task-5-4-fix1-brief.md` 限定）：兩席原審查的全部 Important（規格 I-1～I-3、品質 I-1、I-2）。CI 45749878698 的 log marker 不在簡報原文，是 controller 之後以訊息追加給同一位 implementer（S `STATUS.md` 2026-11-26 12:0x 條目）。品質 I-2 只准 CPM 側修法 (a)；修法 (b)（HomeClosure 結案要求走廊已原生釋放）會改 T4 的檔，沒有授權、沒有使用，T4 的檔沒有改。
- 規格 I-1 的判定（規格複審 B.1，controller 採用）：以原生 `respawnPlayer(old,true,CHANGED_DIMENSION)`、`networkHandler.player`＝新實體、原生移動回原位做的替換，忠實代表 V05「玩家換 instance」。不涉及縮小 V05 驗收，不需使用者裁示。
- 規格複審新 M-1 要記入的判定與偏離（implementer 設計或判定，controller 採用；規格複審判定都不違反 spec）：
  - (a) :329「忽略原 entity」的具名殺手是 uuid-resolve：FULL 時以 UUID 重新取得線上實體來重驗，由 `REPLACED_PLAYER_SELECTED` 殺。兩個等價存活的變異：
    - uuid-only（fix1 簡報字面的變異：兩處 `==player` 改成只核非 null）：同一行仍對原 instance 核 `isAlive()` 與 `!isRemoved()`，原生替換一定先把舊實體標成 removed，所以沒有測試殺得掉它。
    - alive（FULL 時不核 `isAlive`）：同一個重驗裡，`homeCohortHasBuff` 對每位凍結 cohort 成員核 `isAlive`，選門者一定在 cohort 內；死亡後、重生前，`getPlayer(uuid)` 仍是那個死亡實體，所以 cohort 檢查一定失敗。
  - (b) 點門受理回 `CONSUME`（設計稿 §1.1 第 5 步寫 FAIL）。spec §4.2 沒有規定互動的回傳值；CONSUME 讓原版不再接著使用手上的物品，也沒有新增玩家可見文字（X2）。
  - (c) FULL 時的互動距離核 25 格中任一格（設計稿 §8 第 6 項寫 `pos`）。spec :101 的字面是「仍可互動原門」，門就是 25 格；比設計稿寬，但仍在同一扇門旁。
  - (d) 設計 #9 後半「A 停用前（stop 已 latch）點門」對未選定列不成立：spec §9.1 :238 規定 ARMING／SUPERPOSITION／RETURNING 的 StopReason 必須是空的，:243 只有 selected 狀態允許寫 StopReason，程式 `HomeRootFence.latchable` 也要求已選定。改驗 registry 停用：FULL 時 `checkRoot`＝DISABLED、零 selection、只釋票（`root_low_after_full_never_selects` 後段，`ROOT_DISABLED_SELECTED`）。
  - (e) 選定列的 checkpoint 範圍分兩案驗：B 艙體範圍與失敗退避在新案 `selected_checkpoint_failure_keeps_selection_and_lock`；走廊兩筆 lease（含退休中的舊實例）在 `retiring_old_home_door_never_selects_and_selection_cleans_all_leases`；A 不入列沿用 commit 與 COLLAPSING 案。原因：原生 checkpoint 探針一次只能裝一個世界，而 `M5TestHooks.java` 不在授權清單。
  - (f) `proof==null` 的具名化（Step 0 審查 M-8 後半、原規格審查 M-9）交 T5-5。proof 案在 `M7HomeAuthorityGameTests:33`；fix1 簡報表的原文是「只改 `M7HomeCorridorGameTests` 就做得到就做，否則交 T5-5 並記錄」。Authority 檔其實在 fix1 的授權內，交後續是表格的條件造成的；T5-5 簡報要逐檔授權它。
- :796 所列，以及原規格審查 M-9 所列、待結案 docs 記錄的 implementer 決定（implementer 設計，controller 採用）：
  - `M7HomeAuthorityGameTests` 由 Corridor 移到 Select 段（規格審查判定理由成立：只放 Select 類別時，Ubuntu 該段是 0 案）。
  - `HomeEntry` 失敗路徑的延後斷開是全部案的預設；fix1 移除已無作用的 opt-in setter `settleOnFailure()` 與 8 處呼叫（品質 M-9）。
  - 選定列被結案移除後，由 `releaseDormantHomeRuntimes` 釋放 runtime（本體）；fix1 再補 CPM 側：列被回程終局 owner 移除時釋放走廊 space（品質 I-2 修法 (a)）。
  - 返還引擎跳過死亡中玩家：production 改動，位置與理由寫在 M7 note 同節「規格 M-3」。
  - `HomeDoorInteraction` 的例外一律回 FAIL（fail closed）。規格 M-5 不修（controller 決定，fix1 簡報表）：例外改回 empty 會落到一般艙門邏輯（`QuantumBulkheadBlock.onUse` 在 hook 回 empty 時先交候選門、再落到一般艙門）；fix1 只補 log marker。
  - 受理回 CONSUME、互動距離核 25 格：見上方 (b)、(c)。
  - `continueHomeSelects` 排在 `tickHomeRuntimes` 之前；品質複審指出，這個順序是 FULL 見證的結構保證。
- fix1 報告「偏離」節的其他決定（implementer 設計，controller 採用）：
  - 品質 M-5 的注入：沒有用清單外的 `HomeTicketFaultFixture`，在 `M7HomeSelectGameTests` 的 `Gate` 代理加「第一次原生移除丟出」（C6）。INFO 改成帶「已釋放／釋放失敗、由原艙票 owner 續清」。
  - 品質 M-6 的條件放在 200 tick 逾時之後、guard 檢查之前，只讀 flushed 列、不寫；讀 journal 丟出時當作失效、釋票（fail-closed）。
  - 品質 I-2 修法 (a) 的判定條件：清 lease 已送出（`homeMeasuredClearSent`），而且 current、flushed、pending 都沒有這個 SID、也不在隔離。規格複審讀碼確認「列從三份都消失」代表清 lease 已確認。
  - 規格 M-8 的 M4 candidate ledger 以 legacy 列（`journal.records()`）比對；M4 ledger 不是獨立檔，是 legacy 列的 `candidateLedger` 欄位。
  - 完整 JUnit 不經 `gates.ps1`（它的 M6JUnit 總時限是 180 秒），以同一個 Gradle 直接呼叫 `test --rerun-tasks`。
- Minor 的處置與後續分派（controller 決定，不是使用者裁示；不為 Minor 另開 fix round）：
  - T5-5 Step 0（T5-5 本來就要改驗證腳本）：
    - 品質 fix1 F-1：`M7HomeSelectGameTests` 的 `watchReleaseWindow` 沒有 hooks 結束條件。失敗路徑可能留下全域武裝的 journal 寫出故障，連坐同一個 server 之後的案；只會放大失敗，不造成假通過。
    - 品質 fix1 F-3：CPM :1507–1509 的 Javadoc「HOME 列只經 `terminateHome` 的 checked 移除才會從三份都消失」說得太寬，改成「已選定的列只經…」，並補一句「T6 新增選定列的移除路徑時須重驗此前提」。
    - 快照審查 M-1：`gates.ps1:318–324` 在快照之後沿用快照前的 `HasExited`。Gradle 若在快照期間自行退出，`stop` 會寫進已關閉的 pipe，`stdinStop=true` 不實；判定仍是 FAIL／idle（.NET 忽略這個寫入錯誤是推論，未驗）。建議快照之後再判一次。
    - 快照審查 M-2：README（`f8ee0bf` 的 :969）寫「送 stop 後的 60 秒 grace」，與程式（從 `observedAt` 起算）和同節 :975 矛盾；改成「判定成立後的 60 秒 grace」。
    - 快照審查 M-3：`gates.ps1:143`、README（`f8ee0bf` 的 :973）與 commit message 寫的「最壞約 33 秒」偏低，應約 37 秒，另加 CIM 查詢時間。
    - `proof==null` 的具名化（上方 (f)）。
    - 規格 M-6 剩下的 `m7-ci-gametest.ps1:4` 過時字面「目前 Main、Corridor」。
    - 品質 M-12 剩下的「段名守門只在 Main 驗證 step」。
    - `S/README.md` 其他過時字面（結案 docs 起草者發現，不在本次 docs 範圍；行號是 `f8ee0bf` 的）：:940 `m7game=Main:36,Corridor:41`、:903 Corridor 類別仍含 Authority、:915 `-Segment` 的段名列沒有 Select。
  - T5-5：品質 fix1 F-2，原品質 M-7 第 3 點「選定之後死亡」沒有案例。品質複審推論風險低（選定與未選定的返還走同一條引擎，dead-skip 是同一段程式）；T5-5 補案，或明列不做與理由。
  - T6：
    - 品質 M-4：選門票以 SID 釋放（`HomeRootTickets.release(owner,sid)`）。加 PREPARE 票之後改用 lease 身分釋放，一併涵蓋 `releaseHomeSelect` 與 `continueHomeSelects` 的 finally（品質複審）。
    - COLLAPSING 列在 PREPARE／SEALED 的 runtime 生命週期，要和 gateway 的 `removed` 分支、fix1 的 settle 新分支對齊（fix1 報告交後續）。
  - T8 的已知行為更正（規格 M-7、品質 M-8）；取代 :782 的「走廊掉落物在清理時消失」，:782 原文保留、標已更正。fix1 之前的本體報告（S `t5-4-report.md`）「交給後續」寫的「掉落物留在死亡處」「重生在 B 所在世界」也都不正確，不要沿用：
    - 走廊內死亡實際重生在 canonical `minecraft:overworld` 的 world spawn 附近，不是 B 所在的 U；之後被返還引擎送回 exact B。實測三次（`M7_T54_RESPAWN_LANDING`）：GREEN 開發輪 (3.5, 66, -4.5)、focused 第 1 輪 (6.5, 77, -5.5)、第 2 輪 (-4.5, 67, 3.5)。三次都沒有設床；設了床時的落點沒有驗過。
    - 走廊掉落物會被返還引擎隨返還送回 B 艙內，不是消失：`ItemEntity`、`ExperienceOrbEntity` 是受管 pin，`recoverHome` 把非玩家 pin 移到 B 艙內（品質審查讀碼驗證）。
    - 玩家停在死亡畫面不按重生時，列與艙會一直被占用，和離線相同（規格 M-7，讀碼 `SRM:518`，未實跑）。
    - 前提更正：使用者選「維持現行行為（建議）」（2026-11-26 AskUserQuestion，題目與選項說明原文 S `user-t5-4-death-premise-ruling-20261126.md`）。11-25 第 3 題的「他在走廊掉的物品會在走廊清理時消失」是 controller 撰題時的錯誤前提（結案 docs 起草者發現）；controller 向使用者說明上面三點實際行為後重新確認。落實（controller 的執行說明）：不改程式，T8 發行說明照上面三點寫。

#### 2026-11-29：T5 結案（controller）

本段只有加引號的使用者選項標籤與使用者原話是使用者裁示；其餘都是 controller 的決定，或 controller 採用的 implementer 設計與審查判定，各項標明出處。事實紀錄見 M7 note「最新：T5 結案（2026-11-29）」節。T5 以最終 code pin `eedf2fc` 的完整回歸重跑 `run-all-a366fc3e…`（自然 `END ALL exit=0`）與同 SHA CI run `46173905988`（Windows 各 job success）結案。

- 核取框（依 T4 的從嚴規則；逐行判定經一席 docs 審查核對，controller 採用）：Task 5 的 12 行（:313～:331 的 10 行與 :547、:548）勾 4 行：:319、:327、:547、:548。其餘 8 行（:313、:315、:317、:321、:323、:325、:329、:331）有部分改由別的方式證明、只有讀碼、依裁示改以 Windows 模擬，或沒有使用候選 commit，不勾，理由寫在各行末。
- T5-5 的設計（設計稿第二版 S `t5-5-design.md`，設計審查第二版複審 Approved C0／I0／M6 後 controller 核可）：
  - attach 只重建記憶體，不寫 journal、不取 B 票。CPM 以純函式 `homeAttachAction` 決定每個 HOME 列的動作，`restoreHomeSpace` 回填走廊 space；SSM 為需要 B 的列登記 owner `HomeResume`。
  - R1：attach 註冊在 `UniverseLifecycleService` 之前，attach 當下 exact B 一定解析不到，B 來源票延到第一個 tick 起、exact live B 出現才取。
  - 重建 space 的 HOME 門由 `homeDoorAt` 的重建分支攔下、回 FAIL（設計審查 M-4，修法 (a)）。
  - COLLAPSING 一律持 B 來源票，連已清理的也一樣；T6 以自己的 runtime 原地取代 `HomeResume`、沿用同一張票（設計稿 5.1、6.3 的 T6 契約，寫在 `HomeResume` 的 Javadoc）。
  - M7 fixture 不加進 run-all 的 `$ciCases`；最終 code pin 以 SDD 驅動重跑三段正例、`Final` 正例與缺 Corridor 負例，結果納入 accept-check（設計稿第 10 節第 1 點）。`ci-rule-check.ps1` 非 M7 路徑獨立一筆 commit（第 2 點）。S0-2 的 Javadoc 併入 CPM GREEN（第 3 點）。`M7HomeAttachActionTest` 放 Main 段（8.1）。
  - 設計審查第二版的 N-1～N-6 在本體動手前處理（controller 決定）：N-1 第 7、8 列的登入基準改在 B；N-2 基線 2 只做世界 checkpoint；N-3 見證加前置斷言與入口門的反向見證；N-4 加 `entryTicket` 翻轉負控；N-5 QUARANTINED 案以狀態辨識收斂寫出；N-6 fixture 採計比對工作樹 `build.yml` 的 bytes。
- implementer 的偏離（T5-5 報告本體 §6、fix1 §7，controller 採用）：
  - `bLoadedByFormalTicket` 改為「正式 B 來源票已在、上一個 tick 結束時 B 沒有玩家」（`0457d3b`）；M-4 門格見證移到 SERVER_STARTED（`c6e26e1`）。兩次都是測試判定修正，原 root 保留。
  - `MeasuredWorldSaveCheckpoint` 的注入另寫一個 package-private 頂層類 `M7HomeCorridorCheckpointMixin`，放在 `M7HomeCorridorWindowMixin.java` 同一檔（一個 mixin 類只能有一個目標，又不能新增授權清單外的檔）。
  - Select 3 案：QUARANTINED 案以預先隔離走到 quarantine 分支（plan :706 寫的是 `admitHome` CAS 不符）；REJECTED 案以非 NBT 位元組走 `requireAdmissible` 的 IOException 分支（不是「旅程識別碼已有歷史」那一行）。
  - 新增設計稿沒列的 Java 斷言：`checkpointOnce`、`entryTicketNeverTaken`（只有 Java 核，runner 沒有獨立核）、`doorWitnessPrecondition`、`stayedInB`、`noPrepare`、`collapsingLockHeld`。
  - mutation：M3、M7、M8 用 JUnit；M7 擴大成 CLOSE／PASSAGE_READY／SEALED 與 DORMANT 都改成 TICKET_ONLY；M10、M12 有跑，M13 沒跑。fix1 把 M10 改成具名預期（`M7_HOME_REOPEN_RECEIPT_MISSING` 加 reopen log 的「`entry` is null」）；`f1-stayed`（位移 +0.5 格）沒有測到斷言，改用只改 yaw 的 `f1-stayed2`。
- Step 0 的取捨（controller 決定）：S0-15（SelfTest 的 drop／skip／wrong-scope 改選所屬類別在本段至少 2 案的 testcase）與 S0-17（Main 的 summary 也核欄位集合）不做：拆段審查標為「真的發生時再修也可以」與「可選」，交 T8 評估。S0-1 的「讓案例提早逾時」clone 實驗不補（只有讀碼論證加 Select 段 PASS）。
- fix1 的範圍（controller 決定，簡報 S `task-5-5-fix1-brief.md`；S `STATUS.md` 2026-11-27 09:1x）：品質 M-2（`bNotLoadedAtStart`）、規格 M-2（第 7、8 列不移動；第 6、9 列 JOIN 時序）、規格 M-1／品質 M-8（可選的失敗路徑測試，只在既有 hook 可觸發時做；簡報第 1 節第 3 點；結果只有讀碼，見下方 T6 項）、品質 M-3（M10 具名預期）、M-4（短路徑補跑 M7 原生見證與 M9 第二殺手）、M-9（最終 pin 驅動乾跑）、README 實測字面；不改 production。之後 controller 授權 `m7-home-probe.ps1` 把四個新斷言加進 runner 的觀察清單（`eedf2fc`）。
- 本筆 docs 已處理（不另開 fix round）：README 的負控數與耗時改成實測值並標出處（品質 M-1、規格 M-4 的 README 部分、fix1 審查 M-3：補 `bNotLoadedAtStart`、`secondReturnedNextTick`、`firstStayedInB`／`stayedInB` 的斷言名，`:780` 改寫成實測與「未驗」）。
- Minor 與交接事項的分派（controller 決定，不是使用者裁示；不為 Minor 另開 fix round）：
  - T6：
    - `resumeHomes` 與防禦分支只有讀碼的三條路徑：exact B 開服時不是 live 的托管（`SuperpositionSessionManager.java:682–687`）、開服轉 RETURNING 寫出失敗後的退避（`:668–677`）、SEALED 防禦（`:706`）（規格 M-1、品質 M-8）。在原生鏈補見證要新增或改列（會改 57 列矩陣），GameTest 單一 server 不重新 attach；T6 新增 B 端續行時一併評估，或交 T8。
    - B 來源票與 B 收尾票同時持有（品質 M-5）：已清理的 COLLAPSING 帶 StopReason 開服後，第一個 tick 的 `resumeHomes` 取 B 來源票、同一個 END tick 的 `HomeClosure` 因 B 未載入再取 B 收尾票，兩張票同持到列移除。來源票不計 coverage，不重複計入 4096；T5 只有 testmod 造得出 COLLAPSING。設計稿 6.3「兩種票不會同時持有」的敘述因此不成立，T6 定案（例如同 SID 已有來源票、B 載入中時等一拍）。
    - T5-5 報告本體 §9 的 T6 項：`HomeResume` 的 T6 契約；已清理的 COLLAPSING 由 PREPARE 接手；B 長期 `ENTRY_AUTHORITY_INVALID` 的出口（含未選定 RETURNING 與選定 MEASURED／COLLAPSING）；AUTHORITY_UNREADABLE 未開膜的重試；新增選定列的移除路徑時重驗 `settleConfirmedHomeMeasuredRelease` 的前提（S0-2）。設計稿第 14 節另列 DORMANT 的 B 端續行。
    - T4 交給 T5、仍未處理的三項：:257「結構觀測」的通知、:261 ENTRY_STOPPED 的 LOW／INVALID 正式 mint、:270「再操作 B」（B2a-M3）。:259、:265 依 v1.6 C（:548）改寫後已處理（一席 docs 審查 M-2，controller 採用），close 矩陣 39 列不以 B 來源票重跑，見 M7 note。
  - T8：
    - 驗證腳本只讀 `latest.log`，跨本機午夜會誤判（`m7-home-probe.ps1:748`；使用者 2026-11-29 所選選項說明列為已知限制、交後續 task）；CI 在 UTC 午夜（台灣 08:00）也可能撞到；其他 gate 是否有同樣風險未盤點。排在 T8 之前的腳本整理，或 controller 另開小 task。
    - `Invoke-CiRuleStep` 正常分支的 `.Result` 沒有上限（品質 M-7；M7 路徑同一寫法）；兩個 mixin 類同檔（品質 M-6，拆檔要授權）；測試耦合 production 的 log 文字與私有欄位名（品質 M-10）；`ci-rule-check.ps1` M7 路徑指派了自動變數 `$input`，以 `-File` 啟動又給一個開著不關的 stdin 時會卡住（本體報告 §10 第 5 點）。
    - `M7HomeCorridorPhases.java:908` 的註解與 `4c0e646` 的 commit 訊息說 `secondReturnedNextTick` 能抓到「JOIN 當 tick 不返還」，實際抓不到（fix1 審查 M-1）。
    - T5-5 報告本體 §9 的 T8 項：corridor 族 fixture 與 `HomeEntry` 約 80 行的重複程式；退休移除已落盤、走廊幾何未存時的殘塊；開服轉 RETURNING 的寫出失敗、正在退避（最長 12000 tick）時參與者在走廊不被凍結（HOME 門點擊已攔下）。
    - S0-15、S0-17 的評估（見上）。
  - 止損分類的提醒（fix1 審查 M-2，controller 採用）：corridor 第 6、9 列的 `secondReturnedNextTick` 會把已知的 Windows AccessDenied 暫時寫出失敗變成斷言 FAIL；遇到時先查該列 reopen 的 `latest.log` 有沒有「HOME 返回 B 保留 pending」WARN 帶 `AccessDeniedException`，再判定是否屬於 AccessDenied 簽章。
- 執行規則（controller，不是使用者裁示）：上面的 `latest.log` 限制修好之前，完整 run-all 的開始時間要讓整份不跨本機午夜。
- 下一步：T6（HOME 準備、B 膜與 canonical 原生傳送：由入口量子膜原位返回 canonical 原艙）→ T7 → T8。main 合併、tag `m7`、人工代操作、worktree 退役各自另問使用者。

## 2026-11-29～30 T6 切片與追加（controller）

本節只有加引號的使用者選項標籤與使用者原話是使用者裁示；其餘都是 controller 的決定，或 controller 採用的規劃員、implementer 設計與審查判定，各項標明出處。來源是 M7 SDD 的 `t6-slice-plan.md`（只讀規劃員的方案，檔尾是 controller 的採用決定）、`t6-design.md`（第三版，檔尾是 controller 的採用決定）與各片報告、審查；事實紀錄見 M7 note「最新：T6 結案（2026-12-01）」節。記號同上方「檔案責任圖」（`S/`＝`scripts/verification/`）。本節不改上方任何一行的行號；Task 6 的核取框在 T6 結案時才判定，結果寫在各行末，判定摘要見本節最後的「2026-12-01：T6 結案（controller）」小節。

### T6 切片與對應的既有核取行

順序 T6-0 → T6-1 → … → T6-7；切片在 2026-11-29 12:2x 採用，T6-7 在 2026-11-30 16:0x 拆成 T6-7a 與 T6-7b（controller 決定，M7 SDD `STATUS.md`；本節標題的日期依此寫成 11-29～30，結案小節依完整回歸 PASS 的日期寫 12-01）。完整 run-all 只在 T6-7b 跑一次，中間各片做 focused、兩席審查與 push CI。

| 段 | 名稱 | 對應的既有核取行（括號內是該行屬於本段的部分） |
| --- | --- | --- |
| T6-0 | 盤點、設計稿、交 T6 項定案（只寫 SDD） | 沒有專屬核取框（比照 T5-0） |
| T6-1 | canonical 傳送 API（`moveToHome`、四 outcome） | :345（前兩個 RED）、:351（API 部分）、:353（四 outcome 與證據不變式）、:359（前置拒絕零 move、半改後 rollback、rollback 不可能）、:363（canonical 換同 key 外來實例、postcheck 減一欄、假 rollback 成功） |
| T6-2 | HOME 提交與續行 | :347（MEASURED→COLLAPSING、DORMANT 沿原觸發／退避、不因新 instance 擅自開膜）、:355（開服集合） |
| T6-3 | HOME 準備與 READY | :347（才 PREPARE、PREPARE／READY 的重驗、選後不查電位、UNKNOWN）、:349（膜、READY、A 不寫、root 失效進 T4）、:558（系統改門）、:363（選後查 A 電位、PREPARE 先開 B 膜）、T4 :257 |
| T6-4 | B 門攔截 | :355（`onParticipantClose`）、:557、:558（攔截照一般門、roll-forward 未確認拒絕）、:564～:571、:573（7 項變異）、審查焦點 10 |
| T6-5 | 跨越 | :345（`partial_crossing_preserves_deadline`）、:347（跨越前重驗、READY 原 expires）、:351（四朝向、frozen cohort 非騎乘）、:353（TRR）、:355（Crossed→playerdata、rollback 重試、`onEntryStopped`、交 step）、:359、:556、:563（TRR 字句）、:363（先存 player、startup 重開 READY 同 JVM）、T4 :261 |
| T6-6 | 封存與 AUTHORITY_UNREADABLE | :357、:563（另兩種字句與開服提醒）、:558 第 2 點（SEALED 寫入被拒的暫停） |
| T6-7a | 原生 `transfer` 族、CI 第 6 片、驗收驅動 | :361、:363（上述五鏈的 focused、startup 重開 READY 跨 JVM）、T4 :270 |
| T6-7b | W10、完整回歸、採計 | :365 |

### 使用者裁示與 controller 的落實（T6 期間）

選項說明原文與題目見 M7 note「最新：T6 結案（2026-12-01）」節「使用者裁示與原話」與該節所列的 SDD 原文檔。

- GameTest 分段：使用者選「加第 5 段 Passage（建議）」（11-29）；Passage 在 Ubuntu 沒有案例，使用者選「Ubuntu 跳過 Passage 段（建議）」（11-29）；T6-3 之後依 U1 外推，使用者選「T6-4 起新案放第 6 段（建議）」（11-30）。落實（controller）：段名 `Passage`／`HomeDoor`、類別 `M7HomePassageGameTests`／`M7HomeDoorGameTests`；加段比照 T6-1 的 commit A／B（test commit 先暫放既有段，獨立 CI commit 建段並搬移，一席審查）；Passage 段停在 18 案、不搬。
- B 端長期失效：使用者選「不新增出口，記為已知限制（建議）」（11-29）。T6-6 只做有界處置。
- T4 :270 的重跑方式（規劃 Q2）：controller 決定採 (b)，transfer 族另加一列，不改 T4 production 檔、T4 testmod 的 `M7HomeChainPhases` 與既有斷言；例外是 T6-7a 在 `1ec15d7` 依設計稿授權，只在 T4 testmod `M7HomeClosurePhases.rows()` 加 2 行登記 transfer 族（比照 T5-5 的 corridor 族，見下方擴檔）。
- 規劃 R1：opt-in 鉤子（比照 M5 `CollapseSuspendMixin`），T6-0 盤點確認足夠；R4：B 門狀態不與 A 共用 `OriginDoors.doors`；R5：:349 的比較器 15 交 T7 :381，T6 以 `localPresence`＝PASSAGE 加門 passable 代證，:349 不勾並加註。
- T6-5 規格 I-1（TRR 寫入被拒被蓋過）：使用者選「記為已知限制（建議）」（11-30）。不改 T4 檔；spec §9.2 加一則已知限制；T6-6 修字句、放棄時記 ERROR，`pendingSeal` 同樣處理。
- 一次性裁示：T6-1 mutation clone 的 M5 既有案 FAIL，使用者選「不重跑，繼續其他門檻（建議）」（11-29）；完整回歸同 pin 第二次 AccessDenied，使用者選「今晚再重跑一次（建議）」，之後改選「午夜過後立刻跑（建議）」（11-30）。
- 節奏：使用者原話「不要一直鬼打牆了能夠該快下一步」（11-29 22:2x）。controller 的落實（不是使用者裁示）：權限內自己決定並記錄；Minor 不送複審；兩席並行；push 後不等 CI 就開下一片；docs 只在 task 結束做。之後的原話「繼續，T6-3 好了直接往下」「繼續，T6-5 好了直接往下，看一下背景任務」照同一方式落實。

### 擴檔（plan :336、:338、:554 沒有列的檔）

以 `git diff --name-status 43a511f ef9f885` 核對；docs 不列。

- production：`P/superposition/SuperpositionSessionManager.java`（T6-2 `adoptHomeSource`、`HomeResume` Javadoc；T6-3 選門票以 lease 釋放；T6-6 SEALED 釋放與 Q3 有界處置；`57237bc` Javadoc）、`P/corridor/CorridorPageManager.java`（T6-2 的 M-5：`homeAttachAction` 對已清理、帶 StopReason 的 COLLAPSING 回 NONE）。
- JUnit：新增 `J/collapse/M7HomePassageDecisionTest.java`（T6-2 起，`portable.junit`）。
- testmod：新增 `G/M7HomeDoorGameTests.java`（T6-4 起，第 6 段）、`G/M7HomePassageSupport.java`（T6-5，T6-4 品質 M-7）；修改 `G/M7HomeClosurePhases.java`（T6-7a，`rows()` 接上 transfer）。
- 驗證與 CI：`S/m7-ci-gametest.ps1`（T6-1 `Get-M7PlatformSkip`、phantom 負控）、`S/ci-rule-check.ps1`（Passage、HomeDoor 段）、`S/run-all.ps1`（64／128）、`S/README.md`、`.github/workflows/build.yml`（第 5、6 段的執行／驗證／artifact step 與段名守門、原生第 6 片 `transfer`、aggregate 7 份）。
- plan :338 列了、T6 沒有改的檔：`P/collapse/{EntryWatch,PassageService,PassageTransferPolicy,HomeClosure}.java`、`P/persistence/SessionRecoveryManager.java`。T4 的 `HomeRootFence`、`HomeRootTickets`、`HomeEntryTickets`、`HomeEndpointAuthority` 也沒有改（規劃 Q4 的停點沒有觸發）。

### 各片追加的 mutation（:363、:573 以外）

逐項結果與殺手見 M7 note「門檻與證據」。

- T6-1：移動後不再核 overworld（m4，等價存活）；REJECTED 仍呼叫 native（m5）；MOVED 允許帶 rollback（m6）；`CatalogUniverseTarget` 拿掉 schema 核對（m7，JUnit 殺）。
- T6-2：NOT_LOADED 仍消耗觸發（m1）；live 失敗不退避（m2）；拿掉 startup（m3）；提交不在 guard（m4）；不看 queued（m5）；M-5 回退（m6）；先釋放再取票（m7）；有 StopReason 仍提交（m8，原預期等價存活，實際被殺）。
- T6-3：Step 0 s0；m2b；t3～t14（UNKNOWN 寫 STOP、不釋票、退避不加倍、逾時後自己退避、READY 不要求 FULL、unconfirmed 也封存、`/reload` 不重取、結構失效不通知、WARN 不去重、finally 不以 lease 釋放、PREPARE 寫 A 門、PREPARE 寫 FIRST_WRITE）；`releaseHomeSelect` 改回 SID 釋放記為等價存活、沒有執行。
- T6-4：m7b（隔離同 tick）、m8（攔截包進 guard）、m9（journal 不健康仍攔截）、m10（不送 `chamber_busy`）、m11（不取消 SEALED 待關門）、m12（readyPaused 回到旗標）、m13、m14（JUnit）。
- T6-5：21 項（m5 存活、m11 改殺手），見 M7 note。
- T6-6：u1～u8、u8b、u9、c1～c14（c13 未用；u8 等價存活）；fix1 f1～f3。
- T6-7a（原生）：m1～m7 與 fix1 的 m8；m2 對第 2、3 列、m3 對第 5 列預期存活。

#### 2026-12-01：T6 結案（controller）

本段只有加引號的使用者選項標籤與使用者原話是使用者裁示；其餘都是 controller 的決定，或 controller 採用的 implementer 設計與審查判定，各項標明出處。事實紀錄見 M7 note「最新：T6 結案（2026-12-01）」節。T6 以最終 code pin `ef9f885` 的完整回歸 `run-all-dae1fcf8…`（依使用者「今晚再重跑一次（建議）」「午夜過後立刻跑（建議）」在 2026-12-01 午夜後重跑，自然 `END ALL exit=0`）與同 SHA CI run `46409488251`（12 個 job 全 success）結案。

- 核取框（依 T4、T5 的從嚴規則；逐行判定由結案 docs 起草者提出，待一席 docs 審查、controller 採用）：Task 6 的 16 行（:345～:365 的 11 行與 :556、:557、:558、:563、:564）勾 4 行：:345、:361、:363、:556。其餘 12 行（:347、:349、:351、:353、:355、:357、:359、:365、:557、:558、:563、:564）有部分只有讀碼、改由別的方式證明、交 T7，或沒有使用候選 commit，不勾，理由寫在各行末；:557 依一席 docs 審查 C-1 從嚴不勾（controller 決定）。:349 依設計稿 11.4（R5）不勾。
- T4 的核取框不改。T4 :270「再操作 B」由 transfer 族第 7 列 `b-reentry-after-enable` 重跑，fix1 的做法（依真檔登入在 B 艙內、以開服第一次觀察當 CLOSE 凍結前的 B 端觸發）是對設計稿 9.1 第 7 列字面的偏離（controller 決定，`t6-7a-report.md` fix1 節）；證據寫在 M7 note「T4、T5 交給 T6 的事項」。
- T6-0 的設計（設計稿第三版窄審 ✅ C0／I0／M3 後 controller 採用；設計稿檔尾）：R3-M1 由 T6-2 建 `lastTick` 守門後才計數的推進見證；R3-M2 T6-3 改用 `HomeTicketFaultFixture.count`；R3-M3 以 2.4 的判定順序為準；段名盤點由 T6-1 commit B 做，SDD 驗收驅動留到 T6-7 前。第一版審查的 C-1（投影 ledger 未確認時先收斂、仍未確認當技術等待）與 I-1～I-6 在 fix1 處理，第二版的 R2-I1 在 fix2 處理。
- implementer 的設計決定（各片報告，兩席審查判成立，controller 採用）：
  - T6-1 D2：`CanonicalHomeTarget` 的 record 只核 key＝OVERWORLD，live 部分另核；D5：加 JUnit 當 m7 的殺手。
  - T6-2 D2：live 提交被拒後不再 live 重試，等 DORMANT；D14：X1 以同 SID guard 內呼叫 `onRootEvent` 造排隊根事件；`HomeResume` 留著當 B 來源票 owner（設計稿 2.6）。
  - T6-3 D5：PREPARE 遇持久錯配只記 WARN（T6-6 改成封存；期間 HEAD 不出試玩包）；`OriginDoors` 不改；`M7HomeProbe` 追認；t14 記「KILLED（其他斷言）」。
  - T6-4 D2：m9 改由 GameTest 殺；D4：`owns` 自己讀 journal 的隔離；D5：SEALED 的 B 門關門先在 T6-4 做；D7：SEALED 寫入被拒的暫停留 T6-6；zh_tw `chamber_busy` 照 spec :464 逐字。`e0f7c5a` 的 commit 訊息與內容不符，照實記錄、不 amend。
  - T6-5 D2：租期邊界換票；D3：`registerStartupForTest`；D4：反射暫改 journal 的 `terminated`；D5：TRR 寫入 COMMITTED 時當場進 SEALED。
  - T6-6 D3：catalog `loadError` 時 HOME 判 B 未載入而等待（設計稿 2.4 第 2 步、u8 殺手與 10.2 R2-M1 的說法以此為準）；D9：TRR 的「進入 SEALED」與「寫入被拒」兩種字句各一則。規格 M-2 照 spec :269「每instance一次驗證」字面修（fix1 f1）。
  - T6-7a D1、D2（第 6 列不收尾）、D4、D6、D10（驗收驅動改呼叫 T6-4 的五段版 fixture、`main-root-missing` 由 fixture 帶腳本）；D5 規格席判不完全成立，controller 採 (a)（即上面第 7 列的 fix1）。品質 I-1（fixture 綁定 run-all 五段 root、正例必帶 fixture）在 fix1 修。
- Minor 與交接事項的分派（controller 決定，不是使用者裁示；不為 Minor 另開 fix round）：
  - 各片的 Minor 大多在下一片的 Step 0、T6-6 carryover（S `t6-6-carryover.md`）或各片 fix1 處理；只記錄、記入 T6 結案的項目逐條列在 M7 note「已知限制與交後續」。
  - T7：:349 的比較器 15（T7 :381）；到達 title、`transfer_failed`、到達者不再收到通道關閉 actionbar（plan :383）；選定後 B 的 `returnToEntry`（plan :783）。
  - T8：
    - T6-1 品質 M-6、M-7（Ubuntu 平台略過：`Get-M7PlatformSkip` 不看段名；略過紀錄行的 HEAD 沒有與 checkout 比對）。原交 T6-7，T6-6 期間改交 T8。
    - T6-7a 品質 M-6（helper 重複）；品質 M-4（`M7_HOME_TRANSFER_CLOSE`、`M7_HOME_TRANSFER_CROSSED` 沒有 SelfTest 負控）與 `M7_HOME_TRANSFER_RESTART_VERIFY` 沒有 SelfTest 負控。
    - 設計稿 11.2 的 M-5 跨 JVM 見證。
    - 切片規劃採用決定 R2（`t6-slice-plan.md:365`）：T5 結案時「選定後停在 DORMANT」的觀察行為已由 T6 改變（選定後立即 COLLAPSING），T8 的人工清單與發行說明要照新行為寫。
    - accept-check `out.log` 的中文亂碼。
    - SSM 兩條只有讀碼的開服失敗路徑（開服時 exact B 不是 live 的托管、開服轉 RETURNING 寫出失敗後的退避；T5 結案列給 T6，T6-0 報告第 15 項改交 T8）。
    - T4B 待驗的 Ubuntu relatch 變異。
    - `adoptHomeSource` 沿用 T5-5 開服接手的 WARN 字句（T6-2 報告 :186；起草者建議，待 controller 確認）。
    - T5 結案留下的 T8 項照舊（上方「2026-11-29：T5 結案（controller）」段）。
  - 已知限制（使用者裁示的兩項，加上 controller 決定記錄的差異）：TRR／永久封存寫入被拒被根事件或到期蓋過（spec §9.2 已加一則，只寫使用者選項說明的範圍）；CloseIntent 等其他回程終局 owner 收尾與 `retainAll` 時列已被移除也會蓋過，是 controller 補充、只記在 M7 note（不是使用者裁示）；Q3 不新增出口；T6-6 品質 M-8、M-9（與 M5 的差異）。
- 止損：T6-5 jump 案 3 次非預期失敗未停，據實記為止損違反、不重跑（照 T5-4 前例）；之後的簡報寫明「第 3 次即停下交 controller 判斷，不得自行放行」（S `STATUS.md` 2026-11-30 13:4x；T6-6 簡報重申）。T6-4 的 `t6-4-ci-fixture-post-55586b6c` 更正為 implementer 參數錯（工具問題第 1 次），不是斷電中斷。
- 執行規則（controller，不是使用者裁示）：`latest.log` 跨午夜的限制修好之前，完整 run-all 的開始時間要讓整份不跨本機午夜。
- 下一步：T7（開放正常 B 操作、在地提示與端到端回歸）→ T8。main 合併、tag `m7`、人工代操作、worktree 退役各自另問使用者。

#### 2026-12-04：T7 結案（controller）

本段只有加引號的使用者選項標籤與使用者原話是使用者裁示；其餘都是 controller 的決定，或 controller 採用的設計、implementer 決定與審查判定。事實紀錄見 M7 note「最新：T7 結案（2026-12-04）」節（最終證據、各片審查結論、止損與額度）與「M7 已知限制與技術債」節；依使用者 2026-12-01 收斂裁示第 8 條，不另列 SDD 檔的 SHA 表。記號同上方「檔案責任圖」（`S/`＝`scripts/verification/`）。

- 切片：只讀規劃員的 T7-0～T7-5 六段（M7 SDD `t7-slice-plan.md`，12-01 08:0x 採用）依收斂裁示第 1 條收斂為五片：T7-0 設計（只寫 SDD）、T7-1 B 正式入口、T7-2 在地提示、T7-3（Step 0 原生 probe 讀跨午夜輪替檔、Step 1 快照底層封固、生命週期與端到端 GameTest）、T7-4（Step 0 選門提交失敗提示、原生 `formal-home-trip`、W10、完整回歸、採計與結案；原 T7-5 併入）。T7-4 期間另有兩輪只改 testmod 的修正（fix：`7726ed4`、`c27801f`；fix2／2b／2c：`8d1bb67`、`3939eda`、`c1bcd9b`）。GameTest 依使用者「加第 7 段 Entry（建議）」「拆成兩段（建議）」分第 7 段 `Entry`、第 8 段 `EntryTrip`。
- 最終證據：code pin `c1bcd9b`（production 最後一筆 `57c94e7`）；本機完整回歸 `run-all-60e798f0…` 自然 `END ALL exit=0`；同 SHA CI `46702435007` attempt 1 唯一失敗的 transfer 分片依使用者「只重跑失敗的 job 一次（建議）」重跑，attempt 2 的 12 個 job 全 success。數字與原文見 M7 note。
- 核取框：Task 7（:379～:397 的 10 行）與追加項（:577、:578）共 12 行，勾 1 行（:379）；其餘 11 行有部分只有讀碼、改由別的方式證明、列入技術債表，或 Ubuntu 未採計、沒有使用候選 commit，不勾，理由寫在各行末。依收斂裁示第 3 條，T2～T6 的核取框不動。
- 擴檔（plan :370、:372 沒有列、T7 有改的檔；以 `git diff --name-status bcae70b c1bcd9b` 核對，docs 不列）：production `P/chamber/{ChamberControllerBlockEntity（只改 Javadoc，設計審查 N-5）,ChamberMaintenanceInteraction,M7HomeFeedback（新）}.java`；JUnit `J/chamber/M7EntryCoordinatorTest.java`（新）；testmod `G/{M7HomeEntryTripGameTests（新）,M4CandidateTestAccess,M5CollapseDiskEvidence,M7HomeClosurePhases,M7HomeDoorGameTests,M7HomeEntryTicketGameTests,M7HomePassageGameTests,M7HomePassageSupport}.java`、`G/mixin/{M7EntryCoordinatorMixin（新）,M7HomeTransferWindowMixin}.java`、`src/testmod/resources/quantumchamber-test.mixins.json`；驗證與 CI `S/{m7-ci-gametest.ps1,m6-universe-probe.ps1,ci-rule-check.ps1,run-all.ps1}`、`.github/workflows/build.yml`。plan 列了、T7 沒有改的：`P/chamber/{ChamberActivationService,ChamberControllerLoadSyncQueue,ChamberRedstoneService,QuantumBulkheadBlock,ChamberProtectionService}.java`、`P/collapse/HomeDoorInteraction.java`、`G/M5CollapseWindows.java`；`docs/manual-acceptance/2026-11-13-m7-manual-smoke.md` 沒有建立（人工清單依收斂裁示第 5 條移到 T8）。T4 檔只動了 plan :372 列的 `HomeClosure`（T7-1 一行呼叫、T7-2 只在 latch 之後加通知），T4 停止清單上的其他檔沒有改。
- 使用者裁示與原話（T7 期間；選項說明原文見 M7 note 與各原文檔）：「要玩家重新開關門才重試（建議）」「加第 7 段 Entry（建議）」（12-01 07:5x）；「拆成兩段（建議）」（09:0x）；原話「繼續，T7-1 好了直接往下」（12:0x）；收斂裁示（13:52，原文照錄在 M7 note）；「診斷後再放行（建議）」（14:1x）；「停掉回歸，診斷後修（建議）」（22:1x）；「只重跑失敗的 job 一次（建議）」（12-02 提問）。落實與偏離見 M7 note「controller 決定的偏離」。
- Minor 與交接：各片審查的 Minor 依收斂裁示第 0、4 條不修，沒有在後續片處理的都列在 M7 note「M7 已知限制與技術債」表。T7 沒有交給 T8 的功能項目；T8 只做收斂裁示第 5 條。
- 執行規則（controller，不是使用者裁示）：「完整回歸不得跨午夜」在 12-01 17:3x 依收斂裁示第 6 條取消（T7-3 Step 0 經品質席 C0／I0）；12-02 00:2x 因 `S/m7-ci-gametest.ps1` 仍只讀 `latest.log`（M7 GameTest 段跨午夜以 `M7_RUNTIME_MODS` 失敗）恢復生效，至今仍生效。
- 下一步：T8（收斂裁示第 5 條：沿用 T7 的完整回歸與同 SHA CI 的條件、交付檢查負控、whole-branch 審查、人工 smoke 清單、文件）。main ff-only、tag `m7`、人工 smoke 由誰操作、worktree 退役各自另問使用者。

#### 2026-12-04：T8（controller）

本段只有加引號的使用者選項標籤是使用者裁示；其餘都是 controller 的決定，或 controller 採用的審查判定。事實紀錄見 M7 note「最新：T8 結案（2026-12-04，待本 commit 的同 SHA CI）」節與「M7 已知限制與技術債」節；依收斂裁示第 8 條，不另列 SDD 檔的 SHA 表。

- 做法：T8 不寫設計稿，由 controller 列一頁清單（M7 SDD `t8-list.md`）直接派工（收斂裁示第 8 條）。完整回歸與同 SHA CI 沿用 T7 的 `run-all-60e798f0…` 與 CI 46702435007 attempt 2（`c1bcd9b..HEAD` 只有 docs）；交付檢查負控、整分支規格席、整分支品質席與人工 smoke 清單起草並行；人工 smoke 依使用者「由 Claude 代操作（建議）」由代操作員兩輪執行；之後一個起草員寫文件、一席審查。
- 核取框：Task 8（:406～:426 的 11 行）與追加項（:582、:583）共 13 行，勾 7 行（:410、:414、:418、:420、:422、:582、:583）；不勾 6 行（:406 漏 H 列改由人工核對、部分負控未逐案核對；:408 沿用 T7 證據而沒有重新執行、Ubuntu 未採計；:412 dedicated 世界第一趟前沒有備份、路徑／鎖／身分核對沒有逐項紀錄；:416 管理員拆除停止沒有實測；:424 本筆文件的 commit、push 與同 SHA CI 待做；:426 main ff-only 與 tag 另問使用者），理由寫在各行末。
- V11（:442）的「T8 final full 獨立核清單」寫在 M7 note 的 T8 節（規格席 M-6）；它補上 T7 結案時「home capability 1、family 0 沒有具名證據」的缺口，但依收斂裁示第 3 條，Task 7 :393 的核取框不動。
- 交付檢查的「漏 H 列」：負控報告確認現有工具不涵蓋；controller 決定不加腳本，T8 收尾人工核對三件事（人工清單每列有結果、T7-4 B 在 pin 上的 accept-check 正例 `ACCEPT_FAILS=0`、CI 46702435007 attempt 2 的 Windows job 全 success），結果記在 M7 note。
- Minor：整分支兩席的 Minor 依收斂裁示第 5 條不修。規格席 M-1（README 頂端狀態）、M-5（pending 列的收斂點）、M-6（V11 核對清單）在本次文件處理；M-2～M-4、品質席 M-1～M-5 與人工 smoke 的走廊死亡 WARN 進 M7 note 技術債表（規格 M-5 與品質 M-5 合併為改寫既有的 pending 列）。
- 人工 smoke 回報的處置：H03 第 3 步收尾後 A 自動再出發，符合規格的解鎖規則，記為已知行為；H04 第 7 步的 WARN 帶 stack trace 進技術債表；H01 第 5 步（與 H04 第 1 步同一句）「送回 B 的位置」的清單預期改成實測行為並保留原文；準備階段與通道開啟同一秒完成，照清單記錄；Controller 關門時提示被蓋掉，技術債表已列。
- 文件審查：一席審查結果 C0／I1／M10。I-1（M7 note 舊節交給「T8 整分支審查」的兩項沒有處置）在 fix1 補進技術債表，同時以關鍵字（「T8」、fix1 窄審後補「wholebranch」）掃 M7 note 全檔的交 T8 項目；Minor 中 M-2～M-9 在 fix1 修，M-1、M-10 不修；fix1 窄審關閉 I-1，另查出 I-2（T2-M03 漏列）與 M-11，controller 補列 I-2、更新舊標題引用後同席確認。
- 下一步：fix1 窄審之後逐檔 stage、commit、正常 push，讀回本 commit 的同 SHA CI（plan :424）。main ff-only、tag `m7`、worktree 退役各自另問使用者。

#### 2026-12-05：M7 整合（controller）

本段只有加引號的使用者選項標籤與原話是使用者裁示；其餘是 controller 的決定。事實紀錄見 M7 note「最新：M7 整合與工作樹退役（2026-12-05）」節。

- 使用者 2026-12-04 三題分別選「CI 綠後快轉，6 檔先移出（建議）」「建立 tag m7（建議）」「比照 M6 文字紀錄取代備份後刪除（建議）」；2026-12-05 指示「繼續，回歸過了直接寫結案」，controller 讀為把整合與刪除結果改在本筆記錄，不留給 M8 的 Step0。
- 結果：T8 文件 `f2b2c1c` 的 CI 47320260196 只重跑失敗的一個 job，attempt 2 全 success；main 以 `--ff-only` 從 `2255027` 前進到 `f2b2c1c`；tag `m7` 指向 `f2b2c1c`；`.worktrees/m7-return-home` 不備份刪除。
- 核取框：勾 :424、:426，Task 8 與追加項 13 行共勾 9 行；:406、:408、:412、:416 理由不變。:424、:426 的勾選與 main 快轉的前提，都以「單一 job 重跑規則的 pin 指 commit」為前提；若採 code pin 讀法，兩行改回不勾，main 與 tag 由 controller 決定不回退。（2026-12-06 M8 Step0 補記：使用者 2026-12-05 選「每個 commit 各一次（建議）」，採 commit 讀法，兩行維持勾選。）
- 整合結案文件一席審查 C0／I3／M8，I-1～I-3 與 Minor 中的 M-1～M-8（人工清單的單人世界路徑一項除外）在同一筆修正；同席窄審 I-1 PARTIAL、另查出 I-new（第二種讀法的後果漏了 main 快轉與 :426）與兩項 Minor，controller 補正後同席確認 C0／I0／M0。
- 下一步：讀回本筆的同 SHA CI；main 是否前進到本筆另問使用者；M8 開工前確認範圍與優先序。（2026-12-06 M8 Step0 補記：本筆 `acec10f` 的 CI 47493653483 的 12 個 job 全 success；使用者 2026-12-05 選「CI 綠後快轉到 acec10f（建議）」，main 已前進到 `acec10f`；M8 範圍已於 2026-12-06 確認，見 M8 note。）
