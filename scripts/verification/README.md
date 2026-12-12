# M1–M6 驗證 harness

## M6 Task8B2-G 定向

`Minecraft121TemplateAccessGateTest` 驗固定 1.21 manager/template 的 shared wrap、identity 關聯、retire/no-upgrade/nested 與 100ms lease 拒絕；`Minecraft121SettingsContextsTest` 驗同server、epoch、inflight/失敗與 stop 的 lease 失效。這些是 JUnit 單元及離線原生方法證據，正式 server reload/worker 與設定快照成功路徑仍依後續 gate。

```powershell
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite JUnit -TestClass dev.quantumchamber.universe.Minecraft121TemplateAccessGateTest -Label m6-settings-gate
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite JUnit -TestClass dev.quantumchamber.universe.Minecraft121SettingsContextsTest -Label m6-settings-contexts
```

## M6 定向與 CI 入口

目前提供五個互斥 scope：default（其餘）、normal（`m4_normal_*`）、legacy（`m4_legacy_runtime`）、M5（`m5_universe*`）、M6（`m6_universe*`）。XML 依完整 `classname|name` 集合比對，拒絕缺漏、重複、跨 scope、錯 template、failure／error／skipped。同一 batch 可以有多個 testcase；M6 canary 的 `m6_universe_gate` 目前有兩個。

Task 8C-2 加入 `m6_universe_settings_context` 的單一自然開服案例後，M6 Full 精確集合由 9 案增為 10 案；實際清單仍以當次 `scope.json` 的 `expectedCases` 與 XML 逐案核對。`m6-refresh-seal-check.ps1 -Scope Full` 要求 10 案及固定十個 S1a 事件，少一案或任何 failure／error／skipped 均拒絕。

```powershell
pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M6Compile -Label task-compile
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite GameTest -Batch m6_universe_gate -Label g0-green
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite JUnit -TestClass dev.quantumchamber.persistence.PlayerCheckpointStoreTest -Label checkpoint-focused
pwsh -NoProfile -File scripts/verification/run-all.ps1
```

`M6Compile` 只編譯 main/client/test/testmod，不代替 GREEN。M6Compile／M6JUnit／M6GameTest 每 phase 初始上限 180 秒、idle 90 秒；沿用 runner 的 stdin stop 與 finally 復原流程，沒有外層強停。新 M6 mode 保留首次 deadline 原因，即使 grace 內自然 exit0 仍 FAIL；`m6-deadline-check.ps1` 用真 Invoke-Gradle、受控短 deadline 與自然 exit0 假Gradle檢查 total／idle／正常與舊mode，以及退出／仍存活時恢復輸出邊界和取證延遲控制，不啟動 Minecraft。Windows SelfTest 序列執行，Ubuntu 明列此 process-harness 不支援，與 M6 native chains 分開。`M6JUnit` 選定 class 時核 exact suite、case 非空且不得 skipped；未指定 class 時執行全部 JUnit。`m6-focused` 每次先跑受控 scope／JAR／pace 反例，再跑 Move-Fresh 與 owned-root 回歸；受控空目錄殘留必被存在性斷言拒絕。正式 Move-Fresh 行為不變，所有 root 保留。`-Suite Probe -Chain <chain>` 在 Task 7 正式 runner 出現前以 `M6_PROBE_UNAVAILABLE` 拒絕。

新 M6 CI 可寫路徑會直接檢查目標與每層祖先的項目，拒絕 reparse（含斷鏈）與非目錄；世界只能不存在或為實體空目錄，其他 I/O 無法確認時拒絕。輸出 root 在首次建檔前必須被 gitignore，非 ignored 反例必須保持不存在。CI 的自測矩陣依實際平台使用 Junction／SymbolicLink。

M6 GameTest 用獨立 fresh `run/gametest-m6/world`，原世界可恢復 move／逐檔 hash exact restore。server 必帶唯一 `m6Only`、`minTickMillis=10`，不得註冊 M4 boundary 或 M5 suite-end observer；完整當次日誌的 pace 結束列恰一行，`waited>0`、`tps<=100.0`。full 同時核五 scope 與同 HEAD 的 M6 summary，並保留既有 release／sources、main-only 三層與 M3 固定 owner oracle。

CI 使用該 checkout wrapper／Gradle 8.8／Java 21，經 `m6-ci-gametest.ps1 -Platform Windows|Ubuntu` 執行 JUnit、legacy、M6，再核對其實跑 run 的 exact 集合、pace 與內外 JAR 隔離。兩平台 M6 step 初始 15 分鐘、oracle 5 分鐘，原 job 上限 90 分鐘。Windows 原生 checkpoint／owned-process native chains 在 Ubuntu 不支援，`-CheckUnsupportedNative` 只在實際 Ubuntu 保存 `UNSUPPORTED` receipt；Windows 誤用或平台偽裝會被拒絕。

launched 模式先嚴核當次 M6＋legacy 的 exact 集合、XML／runtime log freshness、pace、JAR 與 HEAD，在既有 OutputRoot 寫 `m6-own-summary.json`（`scopeKind=own-scope-only`，含兩 scope 與四份輸入 hash）。此後原 default／legacy／M5 完整檢查仍執行，全部通過才寫終局 `m6-summary.json`；default／M5 缺席、錯 scope 或 skipped 時，own 收據可留，但 step／job 仍 FAIL，不能把 own PASS 當成終局通過。`VerifyOnly` 不產生 own 收據。既有 `-SelfTest` 另以隔離 synthetic fixture 核此先後與 legacy 過期拒絕，不啟 Minecraft，也不以 fixture 收據冒實際 CI 執行。

Windows CI 另以 `m6-ci-main-only.ps1 -Ci` 在獨立7分鐘step執行既有Main runner／三層oracle，保存同SHA的main-ci-receipt與原件hash並always-upload；既有oracle step必需驗此receipt。local run-all經同wrapper仍只跑一次Main並保留原world可恢復move／restore，Ubuntu不加Main-only。Windows預留改8分鐘，job90與M6step15不變。

`ci-rule-check.ps1` 可加 `-M6GameTestXml`、`-M6RuntimeLog`、`-M6RuntimeRoot`、`-M6Artifacts`，複製到獨立 fixture 後執行 workflow 的 M6 oracle 原文（fixture 只放 `-M6RuntimeLog` 這一個檔，輪替檔不進 fixture；跨本機午夜時檢查會變弱，是 M9 Step0b 列的已知限制 B3，見「完整回歸跨本機午夜：改讀當次日誌」）。Windows另需 `-MainReceipt`，可用 `-MainMutation missing-receipt|wrong-head|gametest|testmod|stop|restore|missing-evidence`；每個新fixture改語意後重算外hash，必須以具名原因拒絕，不啟Minecraft。這是本機規則驗證，GitHub CI 成功另以遠端 run／exact SHA 證明。M6 native job／chains 的正式啟用屬 Task 12，此 task 未提前宣稱 native M6 通過。

### M6 Stronghold 競態（Task 4）

```powershell
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite JUnit -TestClass dev.quantumchamber.universe.StrongholdGenerationConcurrencyTest -Label stronghold-junit
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite GameTest -Batch m6_universe_race_stronghold -Label stronghold-worlds
```

JUnit 刻意共用 testmod 的 classes，BeforeAll 核 class 的實際來源、全部 fabric.mod.json、testmod mixin resources 與 Fabric mod list；testmod resources／entrypoint 不得帶入。這是有測試 classes 的 JUnit runtime，不是 main-only。JUnit 使用兩個原生生成 context，透過 collector 屏障檢查真實 count／list／weight 與完整 piece NBT；固定 seed 8128、chunk 32,32 的原版基準為 98 pieces、SHA256 `a80452213409b05c039da03127cc9864ae6f779722541e1256336131bb9bd21a`。另驗例外釋放、同 worker 重用與另一 worker 可繼續。GameTest 使用實際 Overworld／Nether 的 context，以受控測試執行緒呼叫原版整輪入口；這些執行緒不是 Minecraft worldgen executor。真正 worldgen 的 caller 與 `/place` 共用相同原生入口；另一案例在真 server thread 經 dispatcher 執行 `/place structure minecraft:stronghold`，先按原版 StructureStart 擴張後的 box 預載 chunks，再與受控 worker 交錯。

`M6_STRONGHOLD_THREAD` 必證等待的是正式 monitor，且 owner 為第一輪 worker；屏障在第二輪完成或確認此等待後即放行，不要求兩輪同時進入鎖內。正式修補只包 StrongholdStructure.addPieces 整輪，保留原版 piece 遞迴、重試與 RNG。monitor 可重入且例外自動釋放；原版沒有整輪再入 caller，不宣稱第三方 hook／collector 的巢狀整輪安全。原版完整 `/place` 對 WorldChunk 的 PostProcessing 警告以當次原件逐筆歸屬，不壓掉日誌，也不當作 worldgen race。

### M6 Nether Fortress 競態（Task 5）

```powershell
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite JUnit -TestClass dev.quantumchamber.universe.NetherFortressGenerationConcurrencyTest -Label fortress-junit
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite GameTest -Batch m6_universe_race_fortress -Label fortress-worlds
```

Fortress與Stronghold共用同一NativeHarness的原生呼叫、collector屏障、完整piece NBT、worker與清理邏輯；每種類別分別核exact原生method、fields及正式monitor class／identity／owner。Fortress的兩個per-Start清單仍引用static PieceData，屏障讀取兩組generatedCount；單序列固定seed8128、chunk32,32的原版基準為155 pieces、SHA256 `0c60781b533c2b0d82e2f36835d9174a58cc1b72a82cf5035d1cf97150b0149b`。Fortress每輪以原版9參數Structure.Context建構子初始化seed/chunkPos的ChunkRandom，不重用耗過的random。另驗受控collector例外後同／另一worker正常生成。

正式Fortress鎖獨立於Stronghold，只包NetherFortressStructure.addPieces整輪，不更改演算法與RNG。原版此區間不等chunk／server／future，沒有整輪再入caller；第三方collector／hook巢狀整輪不在保證範圍。GameTest以Overworld／Nether兩個真實世界context呼原生入口，受控worker不是Minecraft worldgen executor；另一案例在真server thread經dispatcher執行Nether的/place structure minecraft:fortress，先按registered StructureStart exact box預載chunks，再驗阻擋在Fortress正式monitor、owner是worker，以及command result1、worker state／完整NBT不變、正常停服。

兩種類別的worker啟動後await均在共用清理範圍內；失敗先release，再逐一嘗試有界join，保留主要Throwable，清理失敗附加suppressed。JUnit具名回歸涵蓋屏障前失敗的release／join、第一個join失敗後仍嘗試後續join與原始例外保全；不強停thread。原版/place產生的PostProcessing警告由當次日誌逐筆歸屬，不關閉logger，也不冒稱自然worldgen競態或crash重現。

### M6 End city 競態（Task 6）

```powershell
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite JUnit -TestClass dev.quantumchamber.universe.EndCityGenerationConcurrencyTest -Label endcity-junit
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite GameTest -Batch m6_universe_race_endcity -Label endcity-worlds
```

End city 的正式整輪是 EndCityGenerator.addPieces(StructureTemplateManager,BlockPos,BlockRotation,List,Random) 五參數入口；Structure 私有入口完成內部清單後才送 collector，因此改在只委派的 RNG wrapper 內，於船隻旗標已 true 之後的下一個原版 RNG 呼叫暫停。共用既有 worker／release／有界 join／例外保全，保留完整 piece NBT、船數與 RNG 尾值 oracle；不複製 generator。

JUnit 從 runtime classpath 讀20個真原版 compressed NBT，核 hash／非零尺寸，經原版 Schemas.getFixer及manager.createTemplate，再放入真template cache；每輪建立唯一 nonce LevelStorage session並close，失敗root不刪。fresh九參數Context初始化carver random，先按原版消耗rotation，再傳同一random；固定y80只測layout，不宣稱terrain／biome eligibility。原版有船基準 seed481516、chunk-32,-32、pos-505,80,-505：94pieces、1船，完整NBT SHA256 `d06329e10c9031569b17660abba5d85069ee705fc05145321b5b99daa543925a`，RNG尾值-1076416987575963468、CLOCKWISE_90。無船控制seed8128、chunk32,32為8pieces／0船。另驗正常／例外巢狀恢復父frame、最外層例外清理、同／另一worker重用及無frame直接Part的原字段讀寫。

正式修補以ThreadLocal stack讓每個整輪擁有私有ship flag，涵蓋四Part.init與全部遞迴；三字段存取維持原位置，不回滾collision拒絕前的選船與RNG。finally pop，最後一層remove；無withInitial，無frame查詢立即remove可能的null entry。模板載入仍可能同步讀磁碟／resource／datafix，不新增包整輪的全域monitor或跨worker等待。無frame只沿原字段，不承諾第三方混用root／Part仍能觀察到原版final共享flag；active frame內的直接Part會共用該frame。

GameTest使用End／Overworld兩個真ServerWorld與受控worker，另在真server thread以固定有界外島grid先呼原版createStructureStart／hasChildren挑選合法位置，再經dispatcher執行 `/place structure minecraft:end_city`；按同一registered StructureStart exact bbox預載chunks，驗command result1、worker仍暫停時place完成，以及worker船隻／NBT／RNG不變並正常停服。這不是自然worldgen executor壓測、crash重現、吞吐或任意mod相容性證明。

以下 M1–M5 數字是歷史基準；M6 以當次 scope／summary 原件為準。

M1–M4 automated gates 的 tracked 版本。原本只放在 gitignored 的 SDD workspace `.superpowers/sdd/2026-09-21-m4-candidate-doors/`，刪除 worktree 或 `.superpowers/` 後就無法重跑；這裡的腳本只改路徑、參數與名稱，安全行為（fresh world move／逐檔 hash exact restore、owned roots、拒絕覆寫、main-only 三層 oracle、JAR testmod 檢查）與原始檔相同；PID 過濾等少數邏輯差異與拿掉的核對，逐項列在「來源對照」。

M5 的 gate 擴充也放在這裡。M5 F3c 新增 M5 GameTest run（M5 plan 決策 6）：會配置或物化 Universe、或會留下 M5 record 的 GameTest（batch 前綴 `m5_universe`），在獨立的 fresh 世界 `run/gametest-m5` 執行，不放在 default run。

F6-3e 的 CI 固定明列 default run 在 M5 期間新增的 33 個案例，以及 M5 run 全部 60 個案例；default 的總數仍是 179。比對使用 XML 的結構 `classname` 與完整 `name`（含 Java class 小寫前綴），不能只比方法名。既有 `_windows` 宣告掃描與平台略過規則照常適用；新增或搬動測試時，必須同步維護明列清單。

正常 M5 gate 以通過 SHA／順序檢查的完整當次日誌驗證：不得有 `M5_UNIVERSE_HOLD`；節流結束列恰一行，`waited>0`、`tps<=100.0`（不用 `waitedMs`）；`M5_UNIVERSE_SUITE_END` 保留 catalog 筆數、digest、converged 與 unfinished 的核對，另要求 `initialized=true`、allocation／projection／discovery／catalog 的 `Unconfirmed` 全部為 false。testmod 只在 `SERVER_STOPPING` 保留同 server 的既有權威參考，`SERVER_STOPPED` 讀當時旗標並在 finally 釋放，不建立、寫出或收斂權威。

## 環境需求

- Windows，repo 位於本機固定 NTFS 磁碟（Windows checkpoint 只接受本機固定 NTFS，`_windows` GameTest 與 checkpoint JUnit 都依賴它）。
- PowerShell 7（`pwsh`）；`git` 在 PATH。`m4-recovery-probe.ps1` 與 `m5-collapse-probe.ps1` 另以 Windows PowerShell（`powershell.exe`）啟動 Gradle。
- M2 cohort 故障驗證工具另外需要 PATH 上的 Python 3.8 以上版本，只使用標準函式庫；入口先執行 `python --version` 檢查，不安裝或下載套件。路徑可含空白，輸入／輸出以 UTF-8 處理。
- Java 21。本機驗證使用 Eclipse Adoptium `C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot`（`JAVA_HOME`）。
- Gradle 8.8：預設 `C:/Users/Ben/.gradle/wrapper/dists/gradle-8.8-bin/dl7vupf4psengwqhwktix4v1/gradle-8.8/bin/gradle.bat`，不存在時改用 repo 的 `gradlew.bat`（這條 fallback 尚未實跑；第一次執行需要網路下載 Gradle）；也可用 `-Gradle` 指定絕對路徑。兩者都不存在時直接失敗。
- 執行期間不得有 Minecraft client／server 或其他 Java 程序使用 `run/`。harness 會檢查 live owner 與 `session.lock`，有就拒絕。
- 磁碟空間：一次 `run-all.ps1` 約 0.85 GB。evidence 約 420 MB（`-EvidenceRoot` 下約 260 MB，testmod 固定位置約 160 MB），`run/` 新增的 owned roots 約 420 MB；harness 都不刪除。

## 檔案

| 檔案 | 用途 |
| --- | --- |
| `gates.ps1` | gate 主體。`-Mode Full`（`clean test runGameTest build --rerun-tasks`）、`Legacy`（`runGameTestLegacy`）、`M4NormalGameTest`（`runGameTestM4Normal`）、`M5GameTest`（`runGameTestM5`）、`Main`（main-only `runServer`）、`M3`（lifecycle 4 phases＋transfer 5 phases）、`GameTest`（只跑 `runGameTest`）、`Windows`（3 個 Windows checkpoint JUnit class）、`Inventory`（靜態列出 `@GameTest`）。五個 GameTest run（default、legacy、normal、M5、M6）都核對 XML 是本次 run 寫出的，而且 testcase 集合恰好等於原始碼依 batch 前綴矩陣屬於該 run 的宣告（`scope.json`）：`m4_legacy_runtime` 屬 legacy run，前綴 `m4_normal_` 屬 normal run、`m5_universe` 屬 M5 run、`m6_universe` 屬 M6 run，其餘屬 default run。default、legacy 與 normal 另核對 M4 boundary oracle；M5 run 不註冊 boundary probe，改核對每個 M5 test 自己斷言的 catalog 增量、增量之間的串接（筆數與 digest），以及 suite 結束時（`SERVER_STOPPED`）的 catalog 等於最後一個 test 的結果（`m5-oracle.json`） |
| `gate-evidence.ps1` | 共用唯讀身分、當次完整日誌與失敗 XML 取證；載入只定義函式，不啟動程序或操作世界 |
| `main-oracle.ps1` | 讀 `-Mode Main` 的 gate root：Fabric mod list、runtime classpath／argfiles／DLI、exact server PID class-load 三層都不得有 testmod／clientProbe；另核對 world keys、正常停止與 exact restore |
| `probe-common.ps1` | M4/M5 共用 owned-phase 程序生命週期、具名 Context/State 與診斷；`New-OwnedRoot` 建檔前以 `Assert-OwnedRunAncestor` 驗 canonical Project、run 與全部祖先非 reparse，root 必須直接位於 run 內；dot-source 本身沒有啟動或世界副作用 |
| `m6-harness-safety-check.ps1` | `-Case owned-root -Label <唯一標籤>`：呼叫真實 `New-OwnedRoot`，驗既存／缺少實體 run 可用，junction、非 canonical／相對 Project 與越界 root 輸入以 `OWNED_ROOT_ANCESTOR_UNSAFE` 拒絕且不建設定檔。`-Case move-fresh` 以 AST 載入正式 `Move-Fresh`／`Restore-Root` 及相依函式，定向注入 fresh 建立與備份復原 I/O 故障；驗原世界逐檔 hash／lock、原例外、雙重失敗原因與部分 fresh 現場保存，並驗正常／原目錄不存在的語意。fixture／receipt 分別留在 M6 SDD task-01／task-02 唯一 nonce 目錄，不碰使用者 run、不啟動 Gradle |
| `m4-recovery-probe.ps1` | M4 retained recovery 跨 JVM probe，25 phases（24 正常停止＋1 預期 pending 停寫），每個 phase 一個 JVM。`-SelfTest` 只跑 `readback-fault` 當次日誌判定的合成跨日正例與負控，不啟動 Gradle（M9 Step0b，見「完整回歸跨本機午夜：改讀當次日誌」） |
| `m5-collapse-probe.ps1` | M5 塌縮的跨 JVM crash／restart probe（spec §12 的 crash 窗口），每個 phase 一個 JVM；見「M5 collapse probe」 |
| `ci-rule-check.ps1` | 從 `.github/workflows/build.yml` 逐字抽出 step 的 `run: \|`，在 fixture 複本上以 pwsh 執行；fixture 同時放 default 與 M5 兩份 GameTest XML。可加 XML／原始碼 mutation 證明規則會失敗 |
| `runtime.init.gradle` | 所有 gate 的 Gradle 呼叫都以 `-I` 載入：run* 接 stdin、寫 `classload-<pid>.log` |
| `probe.init.gradle` | M3 gate 另外載入：把 `-Ptask9.*` 轉成 probe 的 system property |
| `run-all.ps1` | 依序跑 Full、Legacy、M5 GameTest、Main＋oracle、M3、M4 recovery、M5 collapse probe、CI 綠燈規則（Windows／Ubuntu 兩個 step），最後以唯讀 summary 核對 |
| `m8-accept-check.ps1` | 完整回歸之後的交付檢查：只讀 run root 的 `console.log`，核對 `END ALL`、`SUMMARY` 與 M7 原生驗證行；任何一項不符就 exit 1（見「完整回歸的交付檢查」） |
| `m2-cohort-failure-fixture.ps1` | CI-W1 的 M2 south cohort 故障驗證入口：暫時套用 testmod adapter，呼叫既有 `gates.ps1 -Mode GameTest`；只有 source 仍是本輪 mutation 時才在 `finally` 還原，外部編輯保留並判 FAIL。另可只準備變體、只分析已保存 gate root，或對 disposable 檔執行 source guard 自測 |
| `m2-cohort-failure-adapter.ps1` | 產生七種互斥故障／等待情境的暫時 Java bytes；不自行修改 source 或執行 Gradle |
| `m2-cohort-failure-oracle.py` | 讀原 XML、execution、manifest 選定的 log、world/source restore，分別記錄原 GameTest verdict 與具名等待／收尾的獨立判讀 |
| `SourceRemapOracle.java` | `verifySourceRemap` 的靜態欄位身分檢查：讀 sources／release JAR，要求 `ChamberControllerBlock.CODEC` 的宣告、引用與發布 Fieldref 同屬本類；不載入 JAR 內 class |
| `source-remap-check.ps1` | 本機定向執行 `verifySourceRemap`，每輪保留獨立 `build/verification/source-remap/` log；正式 `check`／`build` 也會自動執行此檢查 |

CI-S1 的 sources remap 使用 Yarn `1.21+build.9:v2` 加上 `mappings/quantumchamber-codec-identity.tiny`；Yarn layer 保留原 unpick 定義，`mappingsConstants` 精確接回原 Yarn constants。定向檢查：`pwsh -NoProfile -File scripts/verification/source-remap-check.ps1 -Label <label>`。不加 override 時檢查本輪產生的 JAR；`-SourcesJar`／`-ReleaseJar` 僅供舊 artifact 負控，須搭配 `-Expected FAIL -ExpectedFailureCode SOURCE_REMAP_FIELD_REFERENCE_MISMATCH` 或 `SOURCE_REMAP_ENTRY_MISSING_OR_DUPLICATE`，且只有指定 oracle 錯誤才算有效負控。取證預設存於 ignored `.superpowers/source-remap/`，避開後續 `clean`。正式 `build` 經 `check` 執行此 oracle。

F7 Step 0 的定向 harness 驗證入口：`pwsh -NoProfile -File scripts/verification/gradle-task-guard-check.ps1 -Label <label>` 直接載入 `gates.ps1` 的 `Invoke-Gradle`，在檔案操作前攔截，核對 bare／限定 `run` task 的拒絕與 `test` 放行；`pwsh -NoProfile -File scripts/verification/source-remap-init-check.ps1 -Label <label>` 在本工作樹的 ignored fixture 以 Gradle stub 執行來源 wrapper，核對缺目錄初始化、既有目錄、reparse 與 EvidenceRoot 邊界。每輪建立新 root；此入口不啟動 Minecraft。

## 執行

全部 gates（M5 F3c 時約 15 分鐘；F6-1 加上 M5 collapse probe 之後的實測耗時記在 M5 implementation note 的 F6-1 段；以下指令在 repo 根目錄執行，腳本本身依檔案位置找 repo root）：

```powershell
pwsh -NoProfile -File scripts/verification/run-all.ps1
```

成功時最後一行是 `END ALL exit=0 HEAD=<sha>`，倒數第二步印出 `SUMMARY ...`。任何步驟失敗都會印 `END <step> FAIL <原因>` 並停止。

重導 `run-all.ps1` 的輸出時，Gradle daemon 可能繼承外層管線，外層要等 daemon 結束才返回。以本次 `console.log` 的精確 `END ALL exit=0 HEAD=<sha>` 判完成；不能因外層仍等待而重跑已成功的 runtime，也不要為此終止 daemon。取證 pipeline 不使用 `Select-Object -First` 提前截斷執行中的腳本，否則 `finally` 可能無法完成。依本次 phase／run 的 receipt、nonce 與保存 root 定位日誌，不能讀前一 phase 的 `latest.log`。

`run-all.ps1` 不會因工作樹有未提交的變更而拒絕執行，只會在 `console.log` 的 `STATUS` 行列出 tracked 變更。一次 run 要能採計，需同時滿足三個條件：

1. `STATUS` 行沒有 `src/`、build 檔或 `.github/` 的變更。
2. 存在一個 commit C，本目錄每個 `.ps1`／`.gradle` 的 `HARNESS` 雜湊，都等於 C 中同一檔（`git show C:<path>`）的 SHA-256。
3. C 與 run 的 `HEAD` 之間，沒有 `src/`、build 檔或 `.github/` 的差異。

`HARNESS` 是工作樹 bytes 的雜湊。CRLF checkout 時，它不會等於 blob 內容的雜湊，這時改成兩步核對：先確認目前檔案的 SHA-256 仍等於 `HARNESS`，再確認 `git hash-object <path>` 等於 `git rev-parse C:<path>`。

個別執行：

```powershell
$v = 'scripts/verification'
& "$v/gates.ps1" -Mode Full -Label full            # 印出 GATE_ROOT=<gate root>
& "$v/gates.ps1" -Mode Legacy -Label legacy
& "$v/gates.ps1" -Mode M5GameTest -Label m5-gametest
& "$v/gates.ps1" -Mode Main -Label main-only
& "$v/main-oracle.ps1" -Gate <Main 的 GATE_ROOT>
& "$v/gates.ps1" -Mode M3 -Label m3                # -Only universe 或 -Only transfer 只跑一條
& "$v/m4-recovery-probe.ps1"                       # -Only chain,low 只跑指定 chain／scenario
& "$v/m4-recovery-probe.ps1" -SelfTest             # 只跑 readback-fault 當次日誌的合成跨日正例與負控，不啟動 Gradle（M9 Step0b）
& "$v/m5-collapse-probe.ps1"                       # -Only w2,w3 只跑指定 chain
& "$v/ci-rule-check.ps1" -Label win-green -Workflow .github/workflows/build.yml `
    -Step '確認 Windows 原生案例確實執行' -GameTestXml <Full gate>/result-build/gametest-results.xml `
    -M5GameTestXml <M5GameTest gate>/result-build/gametest-m5-results.xml `
    -JUnitDir <Full gate>/result-build/test-results/test -SourceRoot src/testmod/java
```

`ci-rule-check.ps1` 不因規則 FAIL 而 throw，判定看 `<root>/result.json` 的 `verdict`。要證明規則會擋下缺漏或宣告漂移，加 `-Mutation drop|skip|fail -MutationTarget <XML testcase name>`（`-MutationXml m5` 改對 M5 XML）或 `-SourceMutation interpose-annotation -SourceTarget <方法名稱>`，預期 `verdict=FAIL`。`-SourceMutation rename-windows` 把方法與它的 testcase 一起改名為 `<名稱>_windows`，用來驗證 `_windows` 規則的納入與排除（M5 的 `_windows` 案例：Windows step 要求出現在 M5 XML 並實際通過，Ubuntu step 不要求）。`-Mode GameTest`／`Windows`、`-Only` 與 mutation 模式在 2026-10-01 沒有單獨實跑；M5 F3c 實跑過的 mutation 記在 M5 implementation note 的 F3c 段。

## M2 cohort 的 CI-W1 故障驗證

在 repo 根目錄執行；`-Label` 只用英數與連字號。此入口固定使用既有的完整 default GameTest suite，不修改 `gates.ps1`；`-Only` 只屬於 M3，不能篩選 GameTest 案例。證據預設在被 gitignore 的 `.superpowers/verification/m2-cohort-failure/`；正式執行每次建立全新 fixture 與 gate root，原失敗 root 不重跑也不改寫。若另給 `-EvidenceRoot`，必須是本 worktree 內被忽略的路徑。

```powershell
pwsh -NoProfile -File scripts/verification/m2-cohort-failure-fixture.ps1 -Scenario partial-exception -Label ciw1-partial
pwsh -NoProfile -File scripts/verification/m2-cohort-failure-fixture.ps1 -Scenario slow-new60 -Label ciw1-slow -PrepareOnly
pwsh -NoProfile -File scripts/verification/m2-cohort-failure-fixture.ps1 -Scenario partial-exception -SourceGuardSelfTest
pwsh -NoProfile -File scripts/verification/m2-cohort-failure-fixture.ps1 -Scenario slow-old10 -OracleOnly `
    -GateRoot '<先前的 gate root>' -FixtureRoot '<先前的 fixture root>' `
    -OracleOutput '<同 worktree 忽略目錄內的新檔名>.json'
```

正式執行前確認沒有其他 runtime owner。入口核 Java source 與 HEAD 的 Git blob 一致，先備份原 bytes／SHA-256；adapter 只注入 testmod 的具名 south cohort，未命中的等待仍用原 predicate。正式 `gates.ps1 -Mode GameTest` 管理 fresh world 與逐檔 hash 還原；入口以同一個限制其他寫入的檔案 handle 比對與套用 source bytes，`finally` 僅在現值仍為本輪 mutation 時寫回原 bytes。若現值已是原 bytes，不再寫入；若檔案被外部改動、消失、成為 reparse path 或不可安全讀寫，保留現狀與見證，判 FAIL 並保留原 gate 錯。`-SourceGuardSelfTest` 僅用被忽略根的 disposable 檔案測試實際 guard 函式，不啟 Minecraft 或改正式 Java。fixture 的 `setup.json` 與 `verification-sources/` 保存本次三個腳本及本 README 的 bytes／SHA，後續文件更新不會使舊 root 的來源 pin 失效。含空白的路徑作為參數傳入即可；腳本以字面路徑操作，不用手動跳脫空白。

| `-Scenario` | 預期獨立判讀 |
| --- | --- |
| `partial-exception` | 真 partial/chunk 未就緒時受控丟出原錯；原 GameTest FAIL 前正式返還、關閉 owned 連線，下一 batch 的舊 SID 仍乾淨 |
| `timeout-false` | 測試 predicate 強制 false，證明具名等待有限失敗與收尾；不代表 production target 一直未就緒 |
| `slow-old10`／`slow-new60` | 同一具名 stage3 真 pending 時讓 server callback 一次暫停約 25 秒，恢復時仍逐字跑原 predicate；舊 10 秒應有限 FAIL 並清理，新 60 秒應待真 ready 後 PASS。這是受控排程停頓，不是原 Windows CI 時序的精確重現 |
| `request-fault` | 正式返還請求受控拋錯，獨立 witness 確認後仍安全關閉；原錯與 suppressed 請求錯保留 |
| `witness-fault` | 純 witness 持續故障至單一絕對上限；保留原錯、suppressed 與尚未關閉的連線證據，獨立判讀只確認有界失敗，不冒稱清理完成 |
| `late-crosswall` | 純查詢跨過原 wall deadline，後續不再請求或排程；正式返還 witness 成立後晚關閉，保留原 FAIL 與超時 suppressed，不誤記為期限內完成 |

`partial-exception` 等故障案例的**原** GameTest 應是 FAIL：入口只有在原 `execution.json` exit 1、唯一受控案例失敗、`gate.json` 明確記 `GameTest gate exit=1`、捕捉的 gateError 同樣精確，且獨立 oracle `PASS` 時才正常結束。`slow-new60` 則要求原 exit 0、XML 全綠、`gate.json` PASS 且沒有 gateError；scope／boundary 等正式 gate 後段錯誤不能被 cohort oracle 掩蓋。`-OracleOnly` 的 oracle FAIL 會使入口以非零結束，但不修改原 `execution.json`、XML 或 gate verdict。以 `ORIGINAL_GATE_EXIT`、`ORACLE_VERDICT` 分開判讀；細節在 fixture `oracle.json`、`restore.json`、`gate-control.json`、`gate-root.json`，gate 原件在其 `GATE_ROOT`。`-OracleOnly` 僅讀既有原 root 並寫新的報告，不啟動 Minecraft 或改 Java source。這份 fixture 驗證的是**已入場後七段 cohort 移動**的失敗收尾，不涵蓋最前段 `activeReady` 普通等待、其他 M2 caller 或正常 `trustedTeardown` 路徑。

## 新增 M5 GameTest

M5 的 GameTest 分在兩個 run：`M5CollapseGameTests`（default run，只用 SOURCE 或不配置宇宙的 fixture，結束時不留 M5 record）與 M5 run 的四個 class（`M5UniverseGameTests`、`M5UniverseProjectionGameTests`、`M5UniverseDoorGameTests`、`M5UniversePassageGameTests`，見下方第 1–8 點；F6-3c-2 由 `M5UniverseGameTests` 依主題拆出）。兩者共用 `src/testmod/java/dev/quantumchamber/gametest/` 下的 `M5GameTestSupport`（helper 與 fixture）與 `M5TestHooks`（mixin 讀取的靜態 hook）；M5 期間放在 `M4CandidateDoorGameTests` 的 test 也用同一份。`M5CollapseGameTests` 與 M5 run 的 class 不互相借用 helper：需要共用時，先搬進 `M5GameTestSupport`（或 `M5TestHooks`）。M5 run 的四個 class 之間共用的 helper 放 package-private 的 `M5UniverseSupport`，只有一個 class 用到的留在那個 class；catalog baseline、`begin`、`complete`／`awaitConvergedThenComplete` 與收斂的 hold 都在 `M5UniverseHold`（F6-3c-2）。

- **hook 釋放**：每個 test 建一個 `M2CorridorGameTests.TestHooks`，探針、log capture（`captureLogs(hooks)` 建立 capture 並登記關閉）、fixture 的收尾都登記在它上面（後進先出）。排程用 `at(context, tick, hooks, …)` 與 `whenTicks(context, tick, 上限, 條件, ready, 診斷, hooks)`（以 server tick 計的有界等待）：斷言失敗、逾時或例外時先 `releaseAfter`，成功路徑最後 `release()`。test 的程式不得讓例外從 `END_SERVER_TICK` 拋出（GameTest server 會崩潰）；探針只能在 journal flush 的開頭丟出受控的例外。
- **flush 探針與計數探針**：`installFlushProbe(context, probe, hooks)` 把探針裝在 `M5TestHooks.FLUSH_PROBE`（`SessionJournalWindowFaultMixin` 在每次 journal flush 的開頭呼叫）。探針與下一點的 journal 寫出稽核各是一個位置，同一時間只有一個持有者，安裝依序：先在 hooks 登記移除（hooks 已釋放時在這裡就丟出，什麼都不裝）；再在這個 test 的原版 `GameTestState` 登記 TestListener（test 結束時若仍裝著就移除，並記一行 `M5_TEST_HOOK_RESIDUE` WARN，涵蓋 tickLimit 逾時而 hooks 沒有釋放的情況）；最後才安裝。位置已被占用（同一個 batch 的另一個 test 正在使用，或沒有被移除的殘留）時丟 `IllegalStateException`、不覆蓋，訊息列出持有者的 test 與它是否已結束。「記 tick、前 N 次失敗」用 `new FlushFault(server, 訊息, N, 條件)`：條件成立的 flush 記下 server tick（`ticks()`），前 N 次在 flush 開頭受控失敗（`failures()`；之後照常寫出的是 `retries()`；`disarm()` 之後不再失敗）。條件只看 journal 的狀態（current 與 flushed），不分是誰呼叫 flush：只要帶著同一份未確認的變更，任何呼叫端的 flush（受測的寫入、recovery 的 RETRY_FLUSH、其他 session 的寫入）都會被計數，在前 N 次之內也會受控失敗，同一次要寫出的其他變更也跟著失敗。
- **F4b-1 的投影 helper**（M5 run）：`forceProjectionChunks(world, frame, hooks)` 強制載入 frame 的 7×7×7 與水平外擴 `PROJECTION_MARGIN`（8）格涵蓋的 chunk，並在 server thread 上同步載入（先在 hooks 登記解除強制載入），回傳這些 chunk。chunk 本身是同步載入的，但要開始 block ticking（方塊事件、block entity、排程刻與流體才會執行）還要等鄰居非同步產生，而 GameTest server 不以 20 TPS 節流：依賴這些的 test 先以 `whenTicks(…, () -> blockTicking(world, chunks), …)` 等待，判定也等對照組真的發生（有界等待），不用固定的 tick 數。新 chunk 的 entity storage 同樣是非同步載入的：要以原版的 entity 查詢看到 entity，先等它看得到。`projectionTarget(frame, x, y, z)` 是 test 依 spec §9.2 自己寫出的目標方塊（不讀 production 的 `ProjectionWriter`），`projectionMismatches(world, frame, shellOnly)` 列出與目標不符的格。宇宙 U 的投影 test 用 `M5UniverseProjectionGameTests` 的 `resolvedUniverse(context, origin, hooks, (tick, universe, sid, chamber, id) -> …)`：原艙上的 DORMANT NEW 收據、玩家由艙外進入、RESOLVE 物化 U 之後交出，catalog 增量 1。F4b-2 起 RESOLVE 之後的下一個 tick 會進入 PREPARE、自己寫同一個位置的投影，所以 `resolvedUniverse` 在交出之前以 `M5TestHooks.suspendCollapse` 暫停這個 session（偵測 RESOLVE 完成的 callback 早於第一次閘門評估）。
- **F4b-2 的 PREPARE helper**（M5 run）：
  - `collapsedToUniverse(context, origin, hooks, (tick, universe, sid, chamber, id) -> …)`：同 `resolvedUniverse` 但不暫停；交出的 callback 早於 RESOLVE 之後的第一次閘門評估，所以要在 PREPARE 之前佈置的東西（例如站進 volume 的玩家、既有的 Controller、另一座艙的投影、故障注入）都在這個 callback 裡做。`collapsedToUniverse(context, origin, hooks, others, …)` 另把 `others`（都已返還、在艙外）列為收據的原參與者（fix round 1）。
  - `destinationTickets(world, sid)`：這個 session 在 `world` 的預載 ticket（名稱 `quantumchamber_destination`、argument 是 session）所在的 chunk 與 level，從原生 ticket 表唯讀取得；`preloadArea(frame)` 是 test 自己逐格算出的預載範圍（F5-1 起與傳送時的 FULL 檢查同一個推導：艙體 bbox 水平外擴 1 格、再外擴 2 格，F4b-2 spec S-M1）。終局之後，ticket 在塌縮流程的下一個 tick 才釋放：以它為完成條件時放進 `awaitConvergedThenComplete` 的 ready。
  - `installChunkCheckpointProbe(context, worldKey, failFirst, observe, hooks)`：`ChunkSaveCheckpoint.save` 的探針（testmod `ChunkSaveCheckpointProbeMixin`，`M5TestHooks.CHUNK_CHECKPOINT_PROBE`，經 `installHook`）。只看 `worldKey` 的 checkpoint，逐次記下 tick、相關 chunks 與 `observe` 在那一刻的觀察（例如 ledger 的狀態；它也可以在存檔之前改動世界），前 `failFirst` 次在存檔之前受控失敗。
  - `installProjectionWriteFault(context, worldKey, mode, failures, hooks)`：`ProjectionWriter.write` 在 `worldKey`、以 `mode` 寫完（WRITTEN）之後，前 `failures` 次把結果換成 WRITE_FAILED（testmod `ProjectionWriteFaultMixin`，`M5TestHooks.PROJECTION_WRITE_FAULT`，經 `installHook`）；方塊已經寫了，模擬寫入途中丟出例外。`hits()` 是已注入的次數。
  - `rebuildProjectionAuthority(server, bytes)`：下一點隔離規則所說的重建 hook。把 projection ledger 檔以 `bytes`（遺失之前的正式檔）寫回，以反射解除 `CollapseAuthorities` 的遺失標記與投影保護索引的退化，之後權威必須健康、索引不退化，否則丟出。
- **F4b-3 的原艙門 helper**（M5 run）：
  - `M5UniverseSupport` 的 `openOrigin(context, hooks)`（`DormantOrigin.open`，失敗時轉成 test 失敗）與 `releaseThenComplete(context, hooks, witness, 訊息, maxTicks, ready)`（釋放 hooks、斷言 witness 全部成立、以 `awaitConvergedThenComplete` 完成，catalog 增量 1）：PREPARE 系列 test 的前後段，新的 test 也用它們。額外的一位玩家（第二位參與者或非參與者）用 `extraPlayer(context, hooks, frame)`（`M5GameTestSupport.connectOutside`：在 hooks 登記關閉、不受重力、移到門外；失敗時轉成 test 失敗；F6-3c-2）；default run 直接用 `connectOutside`，失敗時自己 `releaseAfter`。
  - F4b-3 起，PREPARE 期間原艙門由塌縮流程擁有：門口沒有 entity、艙內沒有非參與者時是 sealed 量子膜；參與者以 bulkhead 或 Controller 開關門就是 checked 終局。PREPARE 期間不要再以參與者「照一般方式開關門」當 witness（F4b-2 的 P-NEW 已改為斷言量子膜）。
  - `RemoteOrigin.open(context, controller, hooks)`：overworld 遠處的真原艙（與 `NetherChamber` 共用建置；只有它自己強制載入、附近沒有玩家），`whenRegistered` 同 `DormantOrigin`。`unload()`／`reload()` 解除與恢復強制載入，`unloaded()`／`loaded()` 只查詢 chunk 是否 FULL；兩者都以有界等待確認，而且看到 `unloaded()` 之後要多等幾個 tick 再 `reload()`（同一個 tick 內恢復時 chunk 還在記憶體裡，塌縮流程看不到卸載）。COLLAPSING 持有來源 ticket（Controller 所在 chunk 半徑 2），所以只有 SEALED（以及沒有 session 的艙）的來源 chunk 能在同一個 instance 內卸載。
  - `installJournalPutFault(context, sid, state, failures, hooks)`：journal `put` 的決定性拒絕（testmod `SessionJournalPutFaultMixin`，`M5TestHooks.JOURNAL_PUT_FAULT`，經 `installHook`）：這個 session 寫成 `state` 的前 `failures` 次被拒，checked 提交回 REJECTED、journal 不變。
  - `simulateDoorStartup(server, sid)`：以反射模擬重啟之後的第一次觀察（比照 `markStartup`；把 session 加進開服時的集合，並清掉塌縮流程對它「來源艙已載入」的觀察）；真正跨 JVM 的重啟屬 F6。`writeDoor(world, frame, open, membrane)` 以授權寫入直接改 25 格門（例如留下 crash 之後的量子膜），`doorwayEntity(world, frame, hooks)` 在門口放一座不受重力的盔甲座，`doorSealed(world, frame)` 判斷 25 格都是 sealed 量子膜。
  - 原艙門重新套用的 INFO 記下排入時的「下一個 tick（tick N）」與完成時的「tick M」（`reapplyQueuedTicks`／`reappliedTicks`）：正規化（NORMALIZE）沒有其他等待，M＝N；關門要等門口的 entity storage 載入，M≥N。
  - F4b-3 fix round 1 的 helper：
    - `useDoor(world, frame, player)`：直接呼叫原艙門的攔截（`ChamberCollapsePort.doors()`；bulkhead 與 Controller 的 `onUse` 經過同一個 port），回傳處置（PASS／HANDLED／REFUSED），不切換門。用來斷言處置本身，也可以造出「攔截回 PASS 之後門切換被拒」（F5-0 的 `sealed_door_with_a_membrane_keeps_its_pending_close_when_a_player_uses_it`）。
    - `lookupFailingPlayer(world)`：判斷身分時（`isSpectator()`）丟出例外的非參與者（不在世界裡），造出攔截「判斷途中」的非預期例外。
    - `putUncheckedAuthority(server, hooks)`／`removeUncheckedAuthority(server, sid)`：在 journal 的 current 放入／移除一筆沒有 flush 過的 authority（新的 ARMING session，暫停塌縮流程、不與其他 session 衝突），讓 `recoveryWritesSafe()` 為 false。在同一個 callback 內移除（hooks 也登記移除）。
    - `discardDoorwayEntities(world, frame)`：以世界查詢移走門口（25 格門的外框）的所有 entity，回傳數目。chunk 重新載入之後，門口的 entity 是從存檔重新載入的另一個物件，卸載之前拿到的參照已經不在世界裡。
    - `RemoteOrigin.entitiesLoaded()`：涵蓋的 chunk 的 entity storage 都已載入（重新載入之後比 FULL 晚）。
  - F5-0 起原艙門的程式在 package-private 的 `collapse/OriginDoors`（從 `CollapseService` 抽出，行為不變）。`installDoorUseFault(context, sid, frame, hooks)`：原艙門攔截的失敗注入（testmod `OriginDoorUseFaultMixin`，`M5TestHooks.DOOR_USE_FAULT`，經 `installHook`），取代 F4b-3 fix round 1 以反射把 final 的 `Track.backoff` 換成 null 的作法。安裝時就讓這個 session 的參與者開關門的處置（`OriginDoors.endByParticipant`）每次都在開頭失敗（`disarm()`／`arm()` 切換，`hits()` 是注入次數）；`armLookup()`／`disarmLookup()` 另讓這座艙的攔截在找出所屬 session 時失敗（`lookupHits()`）。不要再以反射改塌縮流程的欄位來製造失敗：被換成 null 的欄位會讓之後讀它的程式丟出別的例外，witness 量到的就不是目標行為。
- **F5-1 的通道 helper**（M5 run）：
  - F5-1 起，準備完成的同一個 tick 就在 §10.2 的前置條件成立時 checked 提交 PASSAGE_READY，原艙門改為 passable 量子膜（`doorPassable(world, frame)` 判斷 25 格都是朝向的 passable）。要讓 session 在準備完成之後仍留在 PREPARE，用 `holdReady(context, sid, hooks)`：testmod `CollapseReadyHoldMixin` 掛在 `CollapseService.ready` 的開頭（`M5TestHooks.READY_HOLD`，經 `installHook`），裝著時這個 session 不提交；`release()` 之後不再暫緩，`hits()` 是暫緩的次數，test 要以它當 witness。F4b-3 的 T-MEM、T-FAIL 與 F5-1 的 `m5_universe_passage_crossed_pending`（等原生 autosave 的窗口開始才放行，讓通道的 60 秒從窗口內起算）用它。
  - 要讓通道的時間從原生 autosave 的窗口內起算時（`m5_universe_passage_crossed_pending` 的作法，F5-1 fix round 1）：先 `holdReady`，等暫緩真的發生（`hits()>0`；準備完成之後才會呼叫提交）之後，才開始等 `afterAutosaveClear` 的窗口，窗口開始時才 `release()`。順序反過來時，窗口可能在準備完成之前就開始，放行時暫緩根本沒有發生，通道的起點就不在窗口內。
  - `installStepPause(context, sid, hooks)`（F5-1 fix round 1）：可撤銷的推進暫停（`M5TestHooks.STEP_PAUSE`，經 `installHook`）。裝著、還沒 `release()` 時，testmod `CollapseSuspendMixin` 在 `CollapseService.step` 的開頭取消這個 session 的推進，等同 production 中推進被略過的 tick（journal 有未 checked 的 authority、隔離中、整個 tick 無法執行）；`m5_universe_passage_stale` 用它。與不可撤銷的 `M5TestHooks.suspendCollapse` 不同。mixin 呼叫會計數的 `M5TestHooks.cancelStep`，test 以 `hits()` 當 witness；`M5TestHooks.collapseSuspended` 是同一個判斷的純查詢，不計數（F5-2 Step 0）。
  - `standInDoorway(player, frame, x, y, z, yaw, pitch, velocity)`：把玩家放到來源艙門口的區域座標（同一個世界）。跨越是「上一個 tick 腳在門板中線內側（local z≥0.5）、這個 tick 在外側（z<0.5）」，所以內側與外側要排在相鄰的兩個 tick。`whenTicks` 的起點不要是目前的 tick：`whenTicks` 以排定的 tick 呼叫 `ready`，排在目前的 tick 時，原版可能下一個 tick 才執行它，`ready` 拿到的 tick 就比實際的早一個，之後以它為基準排的兩步可能落在同一個 tick、以雜湊順序執行（F5-1 開發時兩個 test 因此看不到跨越）。同一個 callback 要排很多步時，用 `M5UniversePassageGameTests.sequence(context, tick, hooks, steps)`：每一步的 callback 只排下一步（避開上方「前提」所說的 rehash 風險）。標準的兩步跨越（tick 時在中線內側 z=0.7、下一個 tick 在外側 z=0.3，朝向 0、速度為零）用同一個 class 的 `crossMidline(context, tick, hooks, player, frame, x)`（F6-3c-2）。
  - `installNativeMoveFault(context, player, destination, destinationFailures, otherFailures, hooks)`：通道的原生移動被拒（testmod `SessionTransferFaultMixin` 在 `SessionTransferService.move(ServerPlayerEntity, …)` 的開頭多問一個條件，`M5TestHooks.NATIVE_MOVE_FAULT`，經 `installHook`；既有的 M2 條件不變）：這位玩家往 `destination` 的前 `destinationFailures` 次、往其他世界（回滾）的前 `otherFailures` 次原生移動回 false。1／0 是 `FAILED_ROLLED_BACK`，1／1 是 `FAILED_RECOVERY_REQUIRED`。注入點是 `require = 0`，所以 test 要以 `destinationHits()`／`otherHits()`／`hits()` 當 witness。
  - roll-forward 的寫出失敗之後，recovery 的 RETRY_FLUSH 在下一個 tick 就重試；它的退避（200、400、800…）從它自己的寫出失敗才開始。以 `FlushFault` 讓「未確認」持續到某個時點時，前 N 次要把這次立即的重試算進去（F5-1 的 `m5_universe_passage_recovery_pending` 是 2，`m5_universe_passage_crossed_pending` 是 4）。
  - SEALED(TRANSFER_RECOVERY_REQUIRED) 是永久的 recovery authority，沒有 API 可以終局或重試：`removeFixture` 不移除它（記一則 INFO），留在這個 run 的 journal。它的原參與者不再被佔用，原艙是那個 test 自己的。
  - 「同一座艙可以開新 session」的 M2 入場（`_windows`）：等它真入場（走廊發布 358 扇側門，同 `NetherChamber.whenEntered`）才斷電收尾，等待上限與 `tickLimit` 要給足（`m5_universe_passage_expire` 實測入場約 1300 ticks、返還約 20 ticks）。入場途中（ARMING）斷電的返還不在這裡驗。
- **F5-2 的比較器與量子膜正規化**（M5 run）：
  - 比較器：PASSAGE_READY、已供電、enabled 時 Controller 是 `ChamberState.PASSAGE`、比較器 15；COLLAPSING、SEALED（含 TRANSFER_RECOVERY_REQUIRED）與斷電時是 ARMED（11）。test 以 Controller 的 `chamberState()` 與 `getComparatorOutput` 一起斷言（`M5UniversePassageGameTests.controllerSignal`）。看比較器的斷言要考慮 Controller 每 20 tick 的排程刷新：要證明「某一步自己刷新了 Controller」時，不要等下一個 test tick 再看（排程刷新可能已在同一個 server tick 的 world tick 裡先刷新），改用在那一步的當下記錄的探針。
  - `installSealProbe(context, sid, world, controllerPos, hooks)`：進入 SEALED 的 Controller 探針（testmod `CollapseSealProbeMixin` 掛在 `CollapseService.sealCommitted` 的開頭與 RETURN，`M5TestHooks.SEAL_PROBE`，經 `installHook`）。`before()`／`after()` 是每一次 `sealCommitted` 開頭與 RETURN 那一刻的比較器與 `ChamberState`，`hits()` 是記到的 RETURN 次數，test 要以它當 witness。T-TRR 用它鎖住「進入 SEALED 之後刷新 Controller」：進入 SEALED 時參與者在門口、門已是一般開門，關門是 UNCHANGED（不經門服務的刷新），所以 RETURN 的 11 只來自那一次刷新。
  - 找不到所屬 session 的量子膜（spec §10.6 :613）：已註冊的原艙在 Controller 刷新時，門帶著量子膜、而 presence 不是 COLLAPSE／PASSAGE，塌縮流程就排入下一個 tick 正規化為一般開門。INFO 帶 `TICK_LOG_MARKER`（不屬於任何 session），以 `chamber=<UUID>` 篩選：排入記「找不到所屬 session、卻帶著量子膜的原艙門：下一個 tick（tick N）」，完成記「找不到所屬 session 的量子膜已正規化為一般開門（APPLIED，tick N）」；套用時發現有 COLLAPSING、SEALED、PASSAGE_READY 的 session 時丟棄，記「…不再正規化找不到所屬 session 的量子膜」（帶 `LOG_MARKER` 與 `session=`）。所以 test 收尾（終局 API 移除 fixture、斷電）之後還留著量子膜的原艙，會在下一次刷新被正規化（M5 run 中多數走到 PREPARE 的 test 結束時各一則）；要在 test 期間保留量子膜的原艙，要讓它一直有 M5 塌縮狀態的 session，或不註冊（default run 的 F3b 量子膜 test 用未註冊的艙）。
- **F6-0 的 helper**：
  - `holdEntityStorage(context, world, chunks, hooks)`：原生存檔 checkpoint 的 entity storage 就緒保留（testmod `ChunkSaveCheckpointEntityHoldMixin` 掛在 `ChunkSaveCheckpoint.loaded` 的開頭，`M5TestHooks.ENTITY_STORAGE_HOLD`，經 `installHook`）。裝著、還沒 `release()` 時，`world` 的 `chunks` 在 checkpoint 的就緒判斷（`ChunkSaveCheckpoint.ready` 與 `save` 的前置條件）裡回「entity storage 尚未載入」；只改 checkpoint 自己的判斷，原版的 entity 管理、`ServerWorld.isChunkLoaded` 與走廊的 `leaseReady` 都不受影響。`hits()` 是保留生效的次數，test 要以它當 witness。default run 的 `m5_f60_source_entity_storage`（`M4CandidateDoorGameTests`）用它。M8 T12A 起，投影艙第一次出現之前也以 `ChunkSaveCheckpoint.ready` 等預載範圍的 entity storage，所以保留預載範圍（或包含它的 chunks）也會擋住第一次寫入：M5 的 `prepare_waits_while_another_projection_write_is_unconfirmed`、M7 的 `M7ExploreDoorGameTests.prepare` 與 `first_arrival_kills_everyone_inside_and_keeps_their_items` 靠它停在寫入之前。T12A 審查修正起，M5 的 `prepare_waits_for_a_player_in_the_destination_volume_and_warns_once_after_six_hundred_ticks` 也在玩家擋住重做的期間（到 600 tick 的 WARN 為止）保留預載範圍：重做不等 entity storage，所以 WARN 點名的仍是玩家。這一案的保留在正確的程式上不生效（`hits()` 為 0，只記在 log，不當 witness），用來讓「重做也等 entity storage」的改動以 WARN 點名的對象失敗。
  - F6-0 起，MEASURED 與 COLLAPSING 的走廊清理在 checkpoint 之前先問 `MeasuredWorldSaveCheckpoint.ready`（來源艙與走廊 lease 的 chunks 都已載入、entity storage 也已載入），未就緒時下一個 tick 再試，不清除、不掃描、不存檔，也不記 WARN、不進 checkpoint 的退避。所以「來源 chunk 的 entity storage 尚未完整載入」不再以「保留 receipt 等待安全返還」WARN 出現；要驗 checkpoint 失敗的退避與去重，仍用 `M4CandidateDoorGameTests` 的 checkpoint 探針（`m4_ifix1_checkpoint_backoff`）。
  - `installConvergeFault(context, sid, hooks)`：隔離 session 的收斂失敗（testmod `QuarantineConvergeFaultMixin` 掛在 `SessionRecoveryState.convergeQuarantined` 的開頭，`M5TestHooks.CONVERGE_FAULT`，經 `installHook`）。recovery 的收斂排在塌縮流程之前，test 以 `SessionRecoveryState.quarantine(sid)` 造出的隔離，沒有這個注入時同一個 tick 就被收斂，塌縮流程看不到隔離中的 session。裝著時這個 session 每一次收斂都失敗（recovery 記一則「隔離 session 尚無法收斂」WARN、維持隔離）；`release()` 或 hooks 釋放之後，下一個 tick 收斂（INFO「未 checked authority 已收斂」）。`hits()` 是注入的次數。`m5_universe_door_quarantine` 用它。
  - `installJournalPutFault` 的 `ticks()`：每一次拒絕的 server tick，用來斷言重試的間隔（`m5_universe_seal_rejected_retry`：[R, R+200]，第三次在 R+600 寫入成功，以 `installSealProbe` 的 `after()` 記下 `sealCommitted` 的 tick）。數「被拒」的 WARN 時，以「寫入 SEALED沒有完成（REJECTED）」篩選：寫入成功的那一次若遇到 journal 落盤失敗（Windows 的 `AccessDeniedException`，已知偶發），會另記一則 ROLL_FORWARD_PENDING 的「寫入 SEALED」WARN。
  - 原版 `TestContext` 背後的 `GameTestState` 一律經 `M5GameTestSupport.gameTestState(context)` 取得（testmod 的 accessor mixin `TestContextStateTestAccessor`），runAtTick 表經 `GameTestStateRunnablesTestAccessor`；不要再以反射讀 `TestContext.test`（F4a-0 quality re-review Minor 3）。
- **投影的殘留與隔離（規則，F4b-2 Step 0，F4b-1 quality Q-m8）**：
  - projection ledger 的 entry 不刪除（spec §6.5）：M5 run 中寫過投影的 test（F4b-1 的 GT-P、GT-L，以及 F4b-2 起走到 PREPARE 的 test）留下的 PENDING／COMPLETE entry，會一直留在這個 run 的 ledger 與投影保護索引裡。gate 只串接 catalog 的增量，不串接、也不核對 projection ledger。每個 test 都用自己的原艙（新的 chamber UUID）與自己的宇宙 U（不同的 world key），§9.2 的衝突只看同一個世界，所以殘留的 entry 不會讓其他 test 判成衝突。
  - 索引的退化（§9.3）與權威的執行期遺失（projection ledger 檔在執行期間消失），在同一個 server instance 內都不解除：之後每個 test 的 PREPARE 都會進 SEALED，投影保護也一直套用退化規則。batch 的執行順序不固定（T1：`Batches.createBatches` 以 HashMap 分組），不能靠「排在最後」。所以會讓 projection ledger 在執行期遺失、或讓索引退化的 test，必須在完成之前，以 testmod 專用的重建 hook（F4b-2 的 `rebuildProjectionAuthority`）還原 ledger 檔，並解除權威的遺失標記與索引的退化；hook 登記在 hooks 上，失敗路徑也會執行（F4b-2 的 `m5_universe_prepare_degraded` 是唯一這樣做的 test）。例外是純 tickLimit 逾時：原版在逾時時不執行任何 callback，hooks 不會釋放（`installHook` 的 TestListener 只移除 Slot），重建 hook 也不會執行，所以之後的 test 會看到遺失與退化（PREPARE 一律進 SEALED）。遇到時保留那個 root，以新的 label 重跑整個 M5 run（F4b-2 fix round 1，spec review S-M5）。
  - 未確認的寫入不會讓其他 test 封存：projection ledger 有未確認的寫入時，PREPARE 只等收斂（F4b-2 fix round 1 起，見 `m5_universe_prepare_unconfirmed`）。會留下未確認寫入的 test 仍應在完成之前等它收斂（例如 `awaitConvergedThenComplete` 給足權威的退避，T-PF 是 260 tick），之後的 test 才不必多等。
- **新增的故障注入 hook（規則）**：mixin 讀取的靜態 hook（例如 F4a 的物化失敗、ledger IO 失敗）一律做成 `M5TestHooks.Slot`，並在 `M5GameTestSupport` 新增 `installXxx(context, …, hooks)` 包裝，經 `installHook` 安裝。不要寫成 `static volatile` 欄位：先設值後登記、被覆蓋卻不偵測、逾時後殘留，這三個問題都會重演。target 是 package-private 的 collapse 類別（例如 `OriginDoors`）時，以 `@Mixin(targets = "…")` 指定，package-private 的參數型別以 `@Coerce Object` 收（F5-0 的 `OriginDoorUseFaultMixin`）。`targets` 指定的 class 找不到時（改名或搬移），Mixin 只記 WARN、不套用（sponge-mixin 的 `strict` 預設關閉），`require = 1` 只保護 class 找得到之後的方法選擇器，啟動不會失敗；所以用這種寫法的注入，test 必須有證明注入真的發生的 witness（`hits()` 一類，例如 T-FAIL 的 `closeFailuresWereInjected`），不能只靠「沒有注入時行為不同」（F5-1 Step 0）。
- **F4a 的故障注入**（M5 run）：`installMaterializeFault(context, universeId, hooks)`：這個 UniverseId 的 OVERWORLD 每一次經 lifecycle backend 的物化都回 `FAILED_ROLLED_BACK`（testmod `MaterializeFaultMixin`，掛在 `Minecraft121DynamicDimensionBackend.materialize` 的開頭；沒有建立 world），`calls()` 是 backend 的物化次數。`installCheckedReadFault(context, 檔名, skip, failures, hooks)`：`CheckedNbtFile.readFile` 讀檔名恰為該檔名的檔時（暫存檔的名稱不同，不算），先放行 `skip` 次、之後 `failures` 次丟 `IOException`（testmod `CheckedNbtFileReadFaultMixin`），`hits()` 是已注入的次數。對正式檔注入，寫入時就是「atomic move 完成、讀回失敗」，讀取時就是讀檔的 IO 例外；M4 的 discovery 讀取也經過 `readFile`，所以 discovery 的注入要在收據建立（candidate context 會讀 discovery）之後才安裝。兩者都經 `installHook`，規則同上。
- **原生 autosave 的窗口與 journal 寫出統計**：靠探針計數、而且跨越多個 tick（例如 200 ticks 起跳的退避）的 test，先以 `afterAutosaveClear(context, tick, 名稱, 窗口長度, (start, window) -> …, hooks)` 等到窗口內不會有原生 autosave 才開始注入（降低誤判的機率；開始時以 `installJournalAudit` 安裝稽核，規則同上一點），確認時以 `window.journalWrites(server, 計數, own)` 斷言 `onlyProbed()`：窗口內 journal 正式檔的每一次實際寫出都經過探針，而且探針看到的每一次 flush 只帶 `own` 的 session 的變更。`own` 必須包含 test 自己建立的**每一個** session（fixture、收據、另外寫入的 session），否則它們的 flush 會被判為「其他 session 的 flush」。寫出由 testmod 的 `SessionJournalWriteCountMixin` 統計（`SessionRecoveryState.save(File,…)` 呼叫 `SessionJournalStore.write` 的那一點，不論來源）。違反時 `problems()` 逐則列出旁路的種類：原生 autosave、`server.save`（附呼叫端，例如 `ChunkSaveCheckpoint`）、停服存檔、其他寫出，或其他 session 的 flush；log 另有一行 `M5_JOURNAL_WINDOW` 列出窗口內每一次 flush 與寫出。失敗訊息請附上 `problems()`。
- **塌縮流程的 log（規則）**：塌縮流程（`CollapseService` 與 F4a 起新增的 collapse 類別，例如 F5-0 的 `OriginDoors`）的每一則 log 都必須帶 SLF4J marker `CollapseService.LOG_MARKER` 或它的子 marker `TICK_LOG_MARKER`（不屬於任何 session 的，例如整個 tick 無法執行、原艙門的攔截在找出所屬 session 之前失敗）；能歸屬到 session 的 WARN／ERROR 在訊息中帶 `session=<UUID>`。JUnit `CollapseLogMarkerGuardTest` 掃描 `src/main/java/dev/quantumchamber/collapse/` 下所有 `.java` 守門：每個 `LOGGER.trace/debug/info/warn/error(` 的第一個參數必須是這兩個 marker（跨行的呼叫也算；註解與字串裡的字樣不算）；logger 只能是 `LOGGER = LoggerFactory.getLogger("quantumchamber")`（`LogCapture` 依 logger 名稱擷取），其他名稱的 Logger、`LOGGER` 當成值使用、`LogManager`、`System.out/err`、`printStackTrace` 都算違規；只有 `CollapseService` 可以宣告這兩個 marker。collapse package 以外的類別（例如 `universe` 的 `UniverseLifecycleService`）不在掃描範圍，守門範圍也不擴大：它們的 API 只回傳結果，不記塌縮流程的 WARN；塌縮流程的 WARN 一律在 collapse package 帶 marker 記錄。
- **log 斷言**：「這個 session 沒有塌縮流程的 WARN／ERROR」用 `collapseFlowNeverWarned(capture, sid)`：依 marker 篩選，不比對訊息字串；沒有 sid 的 tick 層級 WARN 以「capture 期間沒有帶 `TICK_LOG_MARKER` 的 WARN／ERROR」涵蓋。判定前它先以 marker 記一行 INFO 探針，capture 讀不到 marker 時丟例外。不分 marker 的「這個 sid 沒有任何 WARN／ERROR」用 `noWarnOrError(capture, sid)`。其他依 marker 的篩選用 `LogCapture.marked(level, marker, 片段…)`。log 斷言一律依 sid 篩選，不斷言絕對筆數或 tick。
- **fixture**：
  - `collapseFixture(…, suspend)`：MEASURED 收據 put＋flush 之後，只經 commitRestore／commitRollForward 進入指定的塌縮狀態。`suspend` 為真時以 `M5TestHooks.suspendCollapse` 暫停這個 session 的塌縮流程（決策 7：集合在同一個 JVM 內不清除；default run 中會產生 MEASURED 的 test 都要在塌縮流程第一次看到它之前加入）。收尾用 `cleanupFixtures`。要在任何寫入之前就把 session 加入 owned 時用 `collapseFixtureOwnedBy(…, owned)`（F6-3c-2 由 `collapseFixture` 的 overload 改名，原本與 `long time` 的 overload 都是 8 個參數）。
  - `DormantOrigin.open(context, hooks)`：真原艙（未供電）＋一位在艙外的真玩家與 log capture。`whenRegistered((tick, chamber) -> …)` 以呼叫當下的 test tick（`context.getTick()`，記為 t0）為基準：t0+2 供電（經 `at`，例外時先釋放 hooks），從 t0+3 起等原艙註冊並進入 IDLE（最多 40 tick），之後交出那個 tick 與 chamber UUID；`own(receipt(chamber, 參與者, 是否選 NEW))` 寫入 DORMANT 收據，收尾時自動移除。選中 EXISTING 的收據用 `existingReceipt(server, origin, 參與者, universeId)` 建立，同樣經 `own` 寫入（F4a）。fresh 世界裡，建立收據的 candidate context 會先建立空的 discovery 檔：比對權威檔 bytes 的基準要在收據寫入之後才取。玩家收到的 actionbar 訊息以 `overlayKeys(connection)` 讀出翻譯 key（讀掉之前的封包，所以可以先呼叫一次清空）。
  - 玩家收到的 actionbar 與 title（F5-3 起；F6-1 Step 0 補進本節）：`hud(connection)` 一次讀掉玩家目前收到的全部封包，回傳 `Hud(overlays, titles)`。`overlays` 是 actionbar 的翻譯 key（overlay 的 `GameMessageS2CPacket` 與 `OverlayMessageS2CPacket`），`titles` 是 title 系列封包依送出順序的描述（`fade <淡入>/<停留>/<淡出>`、`title <key>`、`subtitle <key>`、`clear`、`reset`）。到達提示的預期是 `arrivalTitle(key)`（`["fade 10/70/20", "title " + key]`，字面值）；key 也以 test 自己的字面值斷言（`M5UniversePassageGameTests` 的 `ARRIVED_NEW_KEY`／`ARRIVED_EXISTING_KEY`；`PassageService` 是 package-private，testmod 看不到它的常數）。一律精確比對：「有收到」比對整份 `overlays` 或 `titles`，「沒有收到」斷言清單為空，不要只用 `contains`。
  - 陷阱：`ConnectedGameTestPlayer.drainOutbound(type)` 會讀掉並釋放**所有**型別的封包，只回傳 `type` 的那些。所以 `overlayKeys` 也會讀掉 title，先呼叫 `overlayKeys` 再讀 title 會讀不到。同一個時點要同時看 actionbar 與 title 時，只呼叫一次 `hud`。要清掉之前的封包時，先呼叫一次 `hud`（或 `overlayKeys`）；跨很多 tick 的等待之後要斷言「結束時恰好收到哪些」，在結束之前先清一次（例如 `crossed_write_failure_pauses_the_passage_until_it_converges_then_expires` 在到期之後、收斂之前先清掉兩人的封包）。
  - `NetherChamber.open(context, controller, hooks)`：Nether 的真原艙＋一位在艙內的真玩家（強制載入並以石頭圍住）；`whenEntered(ready)` 沿用 `open` 的 context 與 hooks，同樣以呼叫當下的 tick 為基準：t0+2 供電，從 t0+3 起等真入場、358 扇側門發布。
  - 候選門：`candidateDoor(pages, target, sid, 種類)`、`sourceDoor(fixture)` 回傳 `CandidateDoor(key, cell)`。
- **前提**：
  - 用探針或稽核的 test 必須獨占一個 batch：同一個 batch 的 test 同時執行，第二個安裝會丟出。gate 只對 `m5_universe` 強制一個 test 一個 batch，default run 靠這條規則與安裝時的 fail-fast。
  - 有界等待的總長度（`whenTicks` 的上限、`afterAutosaveClear` 的等待與窗口、`awaitConvergedThenComplete` 的 maxTicks，加上呼叫時的 tick）要小於 `@GameTest(tickLimit = …)`。超過時原版判 test 逾時失敗，之後不再執行它的任何 callback：hooks 不會釋放，探針與稽核只由 TestListener 移除，其他收尾（fixture、log capture、玩家連線）都不會執行。
  - 等 PREPARE 完成（「準備完成」或 PASSAGE_READY）的有界等待：預載是 wall-clock 的 chunk 載入。原版 `TestServer` 不依 20 TPS 節流（`runTasksTillTickEnd()` 只做 `runTasks()`），tick 愈快，同一段預載用掉的 tick 愈多：F6-3b 之前，Ubuntu CI（600～1240 t/s）三次 run 有 16／1／7 個這類「有界等待逾時」，本機（約 1100 t/s）的 PREPARE 中位數約 200 tick、最多約 450 tick，也有偶發逾時。
    - **M5 run 的 tick 節流（F6-3b）**：testmod 的 `TestServerTickPaceMixin` 在 `TestServer.tick` 的開頭記下時間，`runTasksTillTickEnd` 在原版的 `runTasks()` 之後以 `runTasks(() -> 已到期限)` 等到「tick 開始＋最短時間」。等待期間照常執行 main-thread 的工作（不是單純 sleep），tick 本身已超過最短時間時不再等。它只在 system property `quantumchamber.gametest.minTickMillis`（1～1000 的整數毫秒，不合法時開服即失敗）存在時生效，`build.gradle` 只在 `gameTestM5` run 設為 10：每個 tick 至少 10 ms，也就是最多 100 t/s。真實伺服器是 20 TPS（每 tick 50 ms），節流之後更接近實際情況，不是在遮掩 production 的問題。default 與 legacy run 不加：default run 的 175 個在 Ubuntu 三次都通過，它的等待不靠 PREPARE 的預載。不要用 `/tick rate` 代替：TestServer 不等 tick 的結束時間，它沒有節流效果，還會改變 autosave 的間隔（`afterAutosaveClear`）。節流確實生效看得到（F6-3b fix round 1）：第一次實際等待時記一則 INFO（`GameTest tick 節流：每個 tick 至少 10 ms（…）；第 N 個 tick 第一次實際等待`），停服時（`TestServer.exit` 的開頭）再記一則 INFO `GameTest tick 節流 結束：ticks=… waited=… waitedMs=… elapsedMs=… tps=… minTickMs=10`（節流適用的 tick 數、其中實際等待的次數與時間，以及由 wall-clock 估出的 t/s）；F6-3e 起 gate 以完整當次日誌要求結束列恰一行、waited>0 與 tps<=100.0。`waitedMs` 是那幾段等待的 wall-clock，**包含**等待期間照常執行的 main-thread 工作，不是閒置時間（F6-3c-1），不要拿它當「節流多花的時間」或斷言的依據。
    - 節流之後本機的 PREPARE 只用 1～21 tick（設計成要等的除外），400 tick 的窗口至少等 4 秒。F6-3b 量過每個 `whenTicks` 窗口在節流之後的餘裕（M5 note 的 F6-3b 一節）：等 wall-clock 的窗口都在 2 倍以上，預載另外慢 800 ms 時也有 5 倍以上，所以沒有放寬任何窗口；不足 2 倍的只有等 production 以 tick 計的計時（退避 200／400 tick、通道 1200 tick）或依構造不會逾時的窗口，用掉的 tick 不隨機器快慢改變。
    - 上限仍以 production 的 §9.1 門檻 600 tick 為天花板（`CollapseService.WAIT_WARN_TICKS`，從進入 PREPARE 起算；超過時 production 自己記 PREPARE 等待的 WARN，而 M5 test 多半斷言沒有 WARN），`tickLimit` 跟著留足。F6-2c Step 0 起 `passage_ends_with_a_plain_open_door_when_the_source_loses_power` 與 EXISTING 再造訪、退化的三個 test 中 D1 的準備用 600 tick（F6-3c-1 起四處共用 `PREPARE_WAIT_TICKS`（F6-3c-2 起在 `M5UniverseSupport`），理由寫在它的 Javadoc）；其他 test 等 PREPARE 的窗口多半是 400 tick。
  - fixture 的呼叫時點：`whenRegistered`、`whenEntered` 以呼叫當下的 tick 為基準，可以在 test 方法本體（t0=0）或任何 callback 裡呼叫。在 callback 裡呼叫時，它們會在原版迭代 runAtTick 表的途中插入項目（供電與第一次檢查各一項）；同一個 callback 要再排很多項時，留意第 5 點說明的 rehash 風險。

會配置或物化 Universe、或會留下 M5 record 的 GameTest（M5 plan 決策 6）：

1. 依主題放進 `src/testmod/java/dev/quantumchamber/gametest/` 下 M5 run 的四個 class 之一：`M5UniverseGameTests`（catalog 的 harness 自我測試、RESOLVE 與目的地的確定）、`M5UniverseProjectionGameTests`（投影與 PREPARE）、`M5UniverseDoorGameTests`（原艙門與找不到所屬 session 的量子膜）、`M5UniversePassageGameTests`（量子通道）。gate 要求 batch 前綴 `m5_universe` 的 test 都在這四個 class（`gates.ps1` 的 `$M5RunClasses`；F6-3c-2 起，原本只有 `M5UniverseGameTests`）。新增第五個 class 時，同步改 `$M5RunClasses` 與 testmod `fabric.mod.json` 的 `fabric-gametest` entrypoint；`.github/workflows/build.yml` 的兩個檢查 step 以 batch 前綴掃描全部 testmod 原始碼，不列 class，不用改。
2. 一個 test 一個 batch：`@GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_<名稱>")`，`<名稱>` 不和其他 test 共用。batch 依序執行，逐 test 的 catalog 增量才只屬於該 test；共用 batch 時 gate 會失敗。
3. 名稱以 `_windows` 結尾的 test（需要 Windows 原生 checkpoint）：平台略過（`if(!Platform.isWindows()) { context.complete(); return; }`）放在 `begin` 之前，略過時不留下 baseline。Windows 上每個 test 都必須走到最後一步並通過，gate 逐 test 要求一行 PASS 的增量。
4. 第一個動作（平台略過之後）是 `begin(context, "<方法名稱>")`，名稱必須等於方法名稱。它在不是 M5 run 時、在碰 catalog 之前就讓 test 失敗，也檢查開始時已收斂。
   - **失敗不連坐（F6-3b B1，盤點 U6）**：一個 test 在權威寫出失敗之後、收斂之前就失敗時（例如 Windows 原子移動的 AccessDenied），production 只在下一次使用之前收斂，沒有人會替它收斂；原版又在同一個 tick 開始下一個 batch，所以 F6-3b 之前後面每個 test 的 `begin` 都立刻失敗（最多連坐 59 個）。F6-3b 起，M5 run 的每個 test 由原版初始化之前（testmod 的 `M5ConvergenceHoldMixin`，掛在 `GameTestState.tick` 的開頭，只在 `m5Only` 時生效）先問 `M5UniverseHold.holdBeforeBegin`：四個 M5 權威都已收斂時立刻放行（純查詢，行為與原版相同）；有未確認的寫入時，每個 tick 對四個權威各呼叫一次 `convergeIfNeeded`（退避照 production），收斂之後才初始化這個 test，最多等 600 tick（3×`CollapseBackoff.INITIAL_TICKS`；test 的 tickLimit 從初始化之後才起算）。逾時仍未收斂時放行，由 `begin` 照舊失敗。失敗的那個 test 照常 FAIL，只是後面的 test 不再連坐。
     - **前一個 test 通過時不吞掉（F6-3b fix round 1）**：通過的 test 只在 `finish` 完成的那一刻保證已收斂（PASS 的條件含收斂），之後仍可能留下未確認的寫入（同一個 tick 其他的收尾、batch 結束時取消強制載入、之後 tick 的 production）。hold 以「最後一個呼叫 `begin` 的 test」在原版的結果（`GameTestState.isPassed()`，不是 `finish` 寫的 PASS 行）判斷前一個 test：失敗或沒有前一個 test 時照上面的做法；**通過**時記一則 ERROR，照常嘗試收斂（收斂的話再下一個 test 不受影響），並讓下一個 `begin`（通常就是 hold 等的那個 test）以「前一個 test（`<名稱>`）通過之後仍留下未確認的權威：[…]」失敗。F6-3c-1 起這個原因在 hold 放行時才寫成，帶 hold 的結果與等了多久（`…；hold 的結果：converged，heldTicks=<N>）`；逾時是 `timeout（仍未收斂：[…]）`，判定丟出例外是 `error（<例外>）`）。所以所有 test 都通過、test 之間也沒有留下未確認寫入的 run，不會有任何 `M5_UNIVERSE_HOLD` 行。
     - log（都以 `M5_UNIVERSE_HOLD` 開頭）：開始是 WARN `start`（帶前一個 test 與它的結果，例如 `previous=<名稱>(FAIL)`；沒有前一個 test 時是 `previous=none`），前一個 test 通過時改為 ERROR `after-pass`；結束是 INFO `converged`，或 WARN `timeout`（仍未收斂，接下來的 `begin` 會失敗）、WARN `error`（判定丟出例外，放行，由 `begin` 判定）。
5. 最後一個動作二選一：
   - `awaitConvergedThenComplete(context, <預期的 catalog 增量>, <maxTicks>[, <ready 條件>])`：每個 tick 主動呼叫 `CollapseAuthorities.convergeIfNeeded`（catalog 是 checked flush），收斂（而且 ready 條件成立）之後才完成，逾時就失敗。可以在 `waitAndRun`／`runAtTick` 的 callback 裡呼叫：輪詢由專用的 `TimedTaskRunner` 執行，不會在原版迭代 `runAtTick` 的表時插入項目。完成時點之後才到期的 `runAtTick`／`waitAndRun` 檢查不會執行：還沒到期的檢查，必須放進 ready 條件，或排在呼叫 helper 之前、而且在呼叫時已經到期。ready 條件用回傳 false 表示「還沒好」；ready、權威收斂與判定丟出的例外都轉成 test 失敗，不會讓 GameTest server 崩潰。
   - `complete(context, <預期的 catalog 增量>)`：當下就判定。未通過時保留 baseline、不寫增量行，所以可以放在 `context.addInstantFinalTask(() -> complete(context, n))` 裡逐 tick 重試；但只能在最後一步之後註冊（例如在最後一個 `waitAndRun` 的 callback 裡呼叫）。在 test 開頭就註冊的話，runner 從那個 tick 起每個 tick 都嘗試，catalog 增量一達標就 complete，之後排定的檢查不會執行，等於誤判 PASS。判定丟出非 GameTestException 的例外（例如 catalog 不健康）時，complete 把它轉成 GameTestException、之後一直丟同一個，並以原版的 `TimedTaskRunner.fail` 讓 test 確定失敗：在 runner 裡時下一個 tick 失敗，直接呼叫或在 callback 裡時同一個 tick 失敗，不必等 tickLimit，也不會讓 server 崩潰。runner 工作裡自己寫的其他程式碼，也不要丟出非 GameTestException 的例外（原版的 runner 只攔 GameTestException）。
6. 注入失敗的 test，要等 catalog 與四個 M5 權威都收斂之後才完成（衛生規則），否則之後的 NEW 配置會一直等待。權威寫出失敗之後的退避從 200 tick 起跳（`CollapseBackoff.INITIAL_TICKS`，之後加倍），所以這類 test 的 `maxTicks` 要超過 200，`@GameTest(tickLimit = …)` 也要跟著加大（預設 100）。
7. tick 上限：`maxTicks` 要小於 test 的 `tickLimit` 減去呼叫時的 tick。超過 `tickLimit` 的那一個 tick，原版一律判 test 失敗：即使同一個 tick 剛收斂、已寫了 PASS 的增量行也一樣；還沒收斂時以「等待…」的訊息失敗，不會留下 `status=FAIL` 的增量行。
8. 用 `gates.ps1 -Mode M5GameTest`（或 `run-all.ps1`）跑。直接執行 `gradle runGameTestM5` 時，`run/gametest-m5/world` 必須是 fresh 的：gate 從 0 筆開始串接增量，固定 UUID 的 fixture 在舊世界中也會撞到既有紀錄。

「哪些 test 屬於哪個 run」有三份實作：`gates.ps1` 的 `Batch-Scope`／`Declared-GameTests`，以及 `.github/workflows/build.yml` 的兩個檢查 step（「確認 Windows 原生案例確實執行」「確認非 Windows 跨平台案例確實執行」）。CI step 只能是 workflow 內的 `run: |` 原文（`ci-rule-check.ps1` 逐字抽出執行），沒辦法共用腳本，所以三處必須同步：都掃描 `src/testmod/java` 下全部 `*.java`；掃描前先去掉註解行（去掉前導空白後以 `//`、`/*`、`*` 開頭的行，含 Javadoc 內的 `{@code @GameTest}`）；嚴格掃描是 `@GameTest(...)` 緊接 `public void <名稱>(TestContext`；前綴規則是 `m4_legacy_runtime` 屬 legacy run、前綴 `m5_universe` 屬 M5 run、其餘屬 default run（與 testmod 的 `M4LegacyGameTestFilterMixin` 相同）。改其中一處時，三處與 filter 一起改，並以 `ci-rule-check.ps1` 與 M5 gate 重跑。

## M5 collapse probe

`m5-collapse-probe.ps1` 是 M5 塌縮的跨 JVM crash／restart probe（M5 F6-1；spec §12 的 crash 窗口）。JVM 內的部分是 testmod 的 `M5CollapseRecoveryProbe`（entrypoint 與 phase 表）：沒有 system property `quantumchamber.m5collapse.phase` 時不註冊任何 listener、不建立 runner 與 chain，其他 run 不受影響；屬性存在但設定不合法時開服前就失敗。F6-2a 把 probe 拆成幾個 package-private 類別（都在 `src/testmod/java/dev/quantumchamber/gametest/`）：

| 類別 | 內容 |
| --- | --- |
| `M5CollapseRecoveryProbe` | entrypoint、phase 表（`phases()`） |
| `M5CollapseRun` | runner：設定（`Configuration`）、`Phase`／`Step`／`PhaseFactory`、生命週期、`guarded`、`expect`、`halt.json`／`final.json`、讀回前一個正常停止的 phase（`readStoppedReceipt`）、crash 點與 probe 端安裝的 hook（`install`）。F6-2c Step 0 起不依賴 entrypoint 與窗口表（halt receipt 的 detail 描述由窗口表交給 `armCrash`），chain 以唯讀的 `server()`、`source()`、`journal()`、`capture()`、`startupLog()`、`ticks()` 讀它的狀態。F6-2d-1 起 `armCrash` 的兩份取證是不同的型別（`WindowEvidence`：窗口成立的那一刻，`collect(evidence)`；`HaltEvidence`：halt 之前，`collect(detail, evidence)`），互換位置不能編譯；取證失敗的訊息以 `atWindow：…`／`haltEvidence：…` 標出是哪一份。F6-2d-2 Step 0 起 `Phase` 建立時檢查 step 名稱不得重複（receipt 的 witness 以名稱為鍵），重名在 `onInitialize` 就丟出；內部的 `collect` 也收 `WindowEvidence` 的形狀（拿掉同形狀的 `EvidenceWriter`） |
| `M5CollapseWindows` | 窗口表：每個 crash 窗口一列（條件、halt 前取證、restart 開服時的預期 `AtRestart`、PREPARE 的預期）；F6-2c 起也有 PASSAGE_READY 期間與終局的窗口，F6-2d-1 起也有 DORMANT、SEALED 與 COLLAPSING＋DISABLED 的窗口（W8、W9、`AUTHORITY_UNREADABLE`）。F6-2d-2 Step 0 起每一列以 `withRecordKept` 宣告 restart 是否必比對 record 與 halt 當下的摘要（`recordKeptAcrossTheRestart`，`expectAtRestart` 斷言），`serverStartedWithTheDisabled` 跟著 `withCatalogDisabledAtHalt` 斷言。F6-2d-2 B1 起摘要只經 `putRecordAtHalt` 寫入，反向守門（`requireRecordKeptDeclared`，private）與 restart 的比對讀同一個常數 `RECORD_AT_HALT`。F6-2d-2 B2a 起每一列另可以 `withDoorAtStart` 宣告開服時原艙門的預期（`doorAsExpectedAtStart`）；sealed 門的 READY 窗口在 halt 之前共用 `sealedDoorSavedAtHalt`。F6-2d-2 B2 起另有進入 SEALED 的寫入已確認、關門之前的三列（`UNREADABLE_SEALED`、`UNREADABLE_SEALED_DOORWAY`、`PROJECTION_SEALED`）。F6-2e Step 0 起 `withDoorAtStart` 的值是 `OriginDoorState`（原名 `DoorAtStart`），25 格門的 `open()`／`membrane()` 由它以 exhaustive 的 switch 給（`M5CollapseDoors.is` 與 `doorAsExpectedAtStart` 共用，新增值卻沒有對應時不能編譯）；開服時門的預期只以 `withDoorAtStart` 宣告（`READY_COMMITTED`、`READY_HELD` 也改為 `withDoorAtStart(SEALED_MEMBRANE)`，原本 `withDisk` 的 `sealedDoorOnDiskAtRestart` 已拿掉）。F6-2e-1：另有 `PASSABLE_MEMBRANE`（`CROSSED_COMMITTED`、`PASSAGE_TERMINATED` 兩列改以 `withDoorAtStart(PASSABLE_MEMBRANE)` 宣告開服時的 passable 門，取代 `withDisk` 的 `passableDoorOnDiskAtRestart`）；「沒有宣告」不再是 enum 的值 `UNSPECIFIED`，改為 `AtRestart.doorAtStart()` 的空 `Optional`（每個值的 `open()`／`membrane()` 都有定義）；`M5CollapseDoors.closed`／`plainOpen` 與 door chains 的 sealed 判斷都經 `M5CollapseDoors.is`。F6-2e-2：restart 是專屬 phase 的列以 `dedicatedRow` 加入（只給條件與 halt 之前的取證，沒有 `AtRestart`；`Window.atRestart()` 對它丟出，`expectAtRestart`、`requireDoorAtStart` 因此不會靜默讀到一份沒有用的預期；W10 的 `M4_RECEIPT_STEP`）；`OriginDoorState.membrane(frame)` 收 frame；`expectDoorAtStart` 收宣告的 `OriginDoorState`（原本以 `Optional` 當參數） |
| `M5CollapseFixture` | 原艙、參與者清單與它的子集（`Who`：`EVERYONE`、`NOBODY`、`SELECTOR`、`OTHERS`，在 step 執行時才決定）、收據（選門者由收據的 selection 推導）、這條 chain 的 id、共用的查詢與動作（`arm`、`joinAllInTheSourceWorld`／`joinInTheUniverse`／`joinInTheSourceWorld`（F6-2d-1 改名）、依清單順序的 `inListOrder`／`first`、restart 開服時同步載入原艙附近的 `loadAroundTheChamberNow`（F6-2d-1）；ticket 表的查詢是 `M5GameTestSupport.tickets`，F6-2d Step 0）。F6-2e-1：`buildOrigin` 蓋好原艙之後、收據之前以 `clearAroundTheOrigin` 移走原艙附近（Controller 水平 ±32 格、y −16～+32，涵蓋 production 的門口 `doorwayBox`、門外的通道與整座艙）的非玩家 entity（世界生成的動物等，依類型記在 proof 的 `clearedAroundTheOrigin`）；restart 不再清（開服時門口的 entity storage 不一定已載入，之後再移除又會與 production 同一個 tick 的門口判斷交錯）。F6-2e-2：清理的 y 範圍是常數 `CLEAR_BELOW`／`CLEAR_ABOVE`（−16～+32），結果記在 proof 的 `clearedAroundTheOrigin.<label>`（`byType`，以及 bounding box 與 production 的 `doorwayBox` 相交的 `inTheDoorway`；原艙的 label 是 `origin`，W10 的兩座艙是 `new`、`source`，W10 原本另叫 `clearedAroundTheNetherChambers`）；`inside(frame, player)`、`arm(world, who)` 是收 frame／world 的多載（W10 原本另寫一份）；receipt NBT 經 `M5CollapseDiskEvidence.writeJournal` |
| `M5CollapsePassage` | restart 共用的 step：可選的段 `resolve()`、`ready(prepared, who)`、`cross(who)`、`ended(Supplier<End>)`（(b) 終局，F6-2d-1 由 `steps` 拆出），與三段全員跨越、再接 (b) 終局的 `steps(prepared)`；每個 tick 的不變量（`sameDestination` 只在塌縮狀態斷言：DORMANT 還沒有 Destination）；spec §12 的終局 helper（`expectEnd(End)`，`End` 逐人指定位置；這個 session 的 ERROR 的預期是一個 `SessionErrors`：`NONE`（`noSessionError`）、`PERMANENT_ENTRY`（`degraded`，`noFurtherSessionError`）、`STARTUP_REMINDER`（`withStartupReminder(End.Reminder)`，`permanentSealedRemindedOnceAtStartup`；F6-2d-2 B2a 起原因以 `End.Reminder(SealedReason)` 帶入，建立時就拒絕可重試的原因，呼叫端在建立 phase 時建立它），F6-2d-2 B1 由 ERROR 的個數與旗標兩個欄位合成）。F6-2d-2 Step 0 起也提供 chain 共用的 step factory：`counting(name, maxTicks, body)`（step 自己的計數器，body 收到第幾個 tick）、`awaiting(name, waitTicks, [eachTick,] happened, settled)`（F6-2d-2 B2a：每個 tick 問 `happened`，發生或等滿 `waitTicks` 時以 `(tick, happened)` 呼叫 `settled` 的具名斷言、完成；`waitTicks` 是唯一的上限，到時沒有發生時失敗在具名斷言，不是 stepBounded。F6-2e Step 0 起每個 tick 的具名斷言與 proof 放 `eachTick`（在 `happened` 之前呼叫），`happened` 只讀；`waitTicks` 小於 1 時建立 step 就丟出）、`watch(name, ticks, eachTick[, then])`（觀察固定 tick 數，`WATCH_TICKS`＝40；F6-2d-2 起上限恰為 `ticks`，`eachTick` 與 `counting` 一樣收到第幾個 tick（由 1 起）），以及 `steps(prepared, Supplier<End>)`（換 (b) 終局的參數）與 RESOLVE 完成的斷言 `expectResolved()` |
| `M5CollapseDormantChains`、`M5CollapseLiveChain`、`M5CollapseRevisitChains`、`M5CollapsePassageChains` | chain：DORMANT 收據（W2～W6；restart 也用於 W6x）、live session（W1）、EXISTING 再造訪（W6x 的 crash、退化的 setup 與 restart）、通道與終局（F6-2c：W7 與其餘的重啟變體） |
| `M5CollapseRetryChains` | chain：重試與續行跨重啟（F6-2d-1：W8、W9 與它的兩個變體、`AUTHORITY_UNREADABLE`；H7：`w8late`、`unreadablelate`、`waitinglate`）。crash 從 DORMANT 的 NEW 收據開始，restart 由 §7.1／§11.2 的觸發（或開服之後的第一次 RESOLVE）續行，再接 `M5CollapsePassage` 的段。restart builder 與觸發之後的等法在基底 `M5CollapseRestartChains`（F6-2d-2 B1 以純搬移抽出）；W9 的 crash（`materializeFailureCrash`）與 F6-2-07 的 discovery 讀取失敗也經基底（F6-2e Step 0） |
| `M5CollapseRestartChains` | 由觸發（或開服之後的第一次 RESOLVE、閘門的第一次評估）續行的 restart chain 的 abstract 基底（F6-2d-2 B1 由 `M5CollapseRetryChains` 純搬移抽出；`M5CollapseRetryChains` 與 `M5CollapseDoorChains` 繼承它，restart builder 只有這一份）：`restartPhase(crashPhase, id, chamber, steps, afterStarted)`（開服時 `started`：窗口表的斷言、無條件記下開服時的 record `atStart`，再依 `ChamberAtStart` 處理原艙附近的 chunk：`PRELOADED` 同步載入、`UNLOADED` 把 spawn chunks 的半徑改為 0（只移除 spawn ticket，開服當下仍載入，呼叫端要等 `chamberUnloaded`；H7 的 `w8late`、`unreadablelate`）、`AS_SAVED` 不處理（例如 `waitinglate`）。switch 是 exhaustive 的 switch expression；卸載內聯在 case `UNLOADED`，沒有可交給 `afterStarted` 的卸載 helper，所以 `restartPhase(..., PRELOADED, steps, <卸載>)` 那樣的矛盾組合不能以參數表達——F6-2d-2 的 `unloadTheChamberAtStart` 與 `Checked` 同形，仍能編譯，F6-2d-2 B1 修正）；不離開再進入的提交與 SEALED 的重試（`committedWithoutReentry`、`retried(stepName, assertion, reason, count, Await)`）都經通用的 `untilTriggered(stepName, assertion, await, happened, outcome, proofKey)`（F6-2d-2 B2a 起委派給 `M5CollapsePassage.awaiting`；F6-2e Step 0 由 `awaited` 改名）：`Await`（`EDGE` 10／`FIRST_OBSERVATION` 3／`AFTER_THE_LOAD` 20）只有一個上限 `waitTicks`，也是 step 的上限，到時仍沒有發生就由具名斷言判 FAIL；`Await.position`（F6-2e Step 0 起是 `Await` 的欄位，原本由呼叫端另給）是 `Position.UNCHECKED` 時不斷言位置（`EDGE`：由艙外進入或 JOIN 的邊緣之後），`NOT_MOVED_SINCE_THE_JOIN` 時斷言參與者 JOIN 之後沒有移動（`joinedAt`、`notMovedSinceTheJoin`；F6-2d-2 B2a 之前是可為 null 的 `still`）。F6-2d-2 B2a 起基底另提供 `collapsing(record)`、`prepares()`（「進入 PREPARE（閘門成立）」的則數）與 `joinInside()`（JOIN 在艙內並記下 `joinedAt`）。原艙附近是否已載入（`chamberLoaded`）經 testmod 的 split package accessor `dev.quantumchamber.collapse.CollapseServiceTestAccess` 直接呼叫 production 的 `CollapseService.neighborhoodLoaded`。F6-2e Step 0 起基底另提供 crash phase 的共用骨架 `crash(setup, beforeReceipt, install, window, haltTicks)`（build → registered → `beforeReceipt` → receipt（寫入 `setup.receipt()` 建立的收據、原生存檔、`install`、裝上 crash 點）→ enter → committed → halt；原艙與收據由 `CrashSetup(origin, receipt)` 給，DORMANT 的 NEW 收據、一位參與者是 `dormantNewSetup()`）、discovery 的讀取失敗一次 `discoveryReadFails()`，以及開服時原艙門的預期 `requireDoorAtStart(window)`（讀窗口列的 `withDoorAtStart`，沒有宣告時丟出；F6-2e-1 由 `doorAtStart` 改名）。F6-2e-1：`crash` 的前兩步改由 `buildAndRegister(origin)` 給（`M5CollapseRetryChains` 的其他 crash 也用），`CrashSetup` 另有收據寫入之前的動作（`withBeforeWrite`，`waitinglate` 的 crash 也經這份骨架），`untilTriggered` 的 `happened` 與 `awaiting` 同型別（`CheckedCondition`）。F6-3 Step 0：`crash` 的 build 到 receipt 抽成 `throughTheReceipt(setup, beforeReceipt, afterWrite)`（`beforeWrite` → 寫入 `setup.receipt()` 建立的收據、原生存檔 → `afterWrite`；W12 也用），重試 INFO 的計數另有 static 的 `retriesFrom(run, sid, reason)`、`retries(run, sid)`（窗口表的 halt 之前取證也用；F6-3c-1 起繼承它的 chain（`M5CollapseDoorChains`、`M5CollapseRetryChains`、`M5CollapseConvergenceChain`）的重試計數都經它們，`M5CollapseDoorChains`、`M5CollapseRetryChains` 不再各寫一份查詢；不繼承它的 `M5CollapsePassageChains` 在 trr 的失敗訊息列出重試 INFO 的內容本身，仍自己查詢：F6-3c-2 依 F6-3c-1 spec nit 改窄）。F6-3c-2 起另有 static 的 `sealedRecordKept(run, sid, sealed)`（record 的 flushed 與 current 都與封存時相同；`M5CollapseConvergenceChain` 的四處與 `M5CollapseRetryChains` 的一處原本各寫一份） |
| `M5CollapseDoorChains` | chain：PREPARE 的原艙門跨重啟（F6-2d-2 B1：`waitingdoor`、`preparedoor`，共用窗口表的 `READY_HELD`）與 SEALED 的原艙門跨重啟（F6-2d-2 B2：`sealclose`、`sealdoorway`、`sealmembrane`、`sealmembranejoined`）；crash 都經基底的 `crash(dormantNewSetup(), beforeReceipt, install, window, haltTicks)`（F6-2e Step 0 由這裡移到基底），開服時與排入時斷言的門由窗口列讀（`requireDoorAtStart`），只對一條 chain 有效的狀態依 chain 分組（`WaitingDoor`、`PrepareDoor`、`SealedDoor`）；繼承 `M5CollapseRestartChains` |
| `M5CollapseDoors` | 跨重啟的原艙門斷言共用的 static 查詢與 step（F6-2d-2 B2a 由 `M5CollapseDoorChains` 純搬移抽出，`M5CollapseDormantChains` 因此不再依賴 door chains）：`closedDoorKeptByTheReapply`（`w2`、`w3`、`w5` 的 restart 用：本來關著的門在重啟之後的重新套用之後仍關著）與 `closedDoorStillKeptAtTheJoin`、重新套用的 INFO 的查詢（`reapplyQueued`、`reapplied`，比照 GameTest 的 `reapplyQueuedTicks`／`reappliedTicks`）、門的狀態（`closed`、`plainOpen`、`doorCenter`）。待套用的門經 testmod 的 split package accessor `dev.quantumchamber.collapse.OriginDoorsTestAccess`（`pendingGoal(server, chamber)`，反射讀 production 的 `OriginDoors.doors`，只查詢；F6-2d-2 B2 另轉出 production 的門口判斷 `doorwayOccupied`、`doorwayEntitiesLoaded`）。F6-2d-2 B2 另加 `Queued.closeAfterARestart`、套用的 INFO 的目標與 tick（`applied`）、取消關門的 INFO（`cancelledCloses`）、門是否是窗口表的 `OriginDoorState`（`is`）與門口的盔甲座（`spawnDoorwayStand`）。F6-2e Step 0 起 `closedDoorKeptByTheReapply` 的套用也經 `awaiting`；比對的目標名稱是 `OriginDoorsTestAccess.CLOSE_ON_SEALED`、`NORMALIZE`（取自 production 的 `OriginDoors.DoorGoal`，那裡改名時不能編譯）。F6-2e-1：門口的盔甲座 `doorwayStands`（production 的 `doorwayBox`，經 `OriginDoorsTestAccess.doorwayBox`；門口的斷言只數它），`closed`／`plainOpen` 經 `is`。F6-2e-2：`is(world, frame, state)`（`is(run, state)` 委派給它），W10 的三處門判斷與窗口表的 sealed 條件（原本 `M5GameTestSupport.doorSealed`）都經它。F6-3 Step 0：passable 量子膜的最後兩處（`M5CollapsePassage` 的 PASSAGE_READY、`terminaldoor` 的 halt 之前，原本 `M5GameTestSupport.doorPassable`）也經 `is(run, PASSABLE_MEMBRANE)`，probe 不再呼叫 `doorPassable` |
| `M5CollapseUnsupportedChain` | chain：W10（F6-2e-1，spec §12 第 11 點、§11.3；交接清單 F6-2-04），M4 時期的 Nether／End 收據跨真重啟（`w10`）。不繼承 `M5CollapseRestartChains`、不經它的 crash 骨架（前提是由收據提交 COLLAPSING）：crash 與 restart 都是專屬的 phase，fixture 只用來持有 Nether 的 live NEW 這一筆（`connectParticipant`、`adopt`、`recordReceipt`、`readCrashReceipt`）。窗口是 `M4_RECEIPT_STEP`（F6-2e-2 起由既有的 `CollapseServiceCrashWindowMixin` 在 `CollapseService.step` 的開頭接著 `DORMANT_STEP`、`SEALED_STEP` 派發，F6-2e-1 的 `CollapseServiceM4ReceiptWindowMixin` 已拿掉；窗口表的那一列以 `dedicatedRow` 加入，只給條件與 halt 之前的取證，restart 不經 `expectAtRestart`）。F6-2e-2：`returned`、`cancelled` 經 `M5CollapsePassage.awaiting`（上限 200、400 與原本手寫的等待相同，到時沒有發生時失敗在 `returnedWithoutCommitting`、`cancelledAfterTheRetainedRecovery`），`cancelled` 另斷言執行期間一觀察到 flushed DORMANT 就取消（`newCancelledOnTheFirstDormantObservation`：F6-2e-3 起由 journal 寫出的探針記下取消的寫出，與第一次寫成 DORMANT 的寫出在同一個 server tick；原本以 step 觀察到的 tick 量、容許差 1。F6-3 Step 0 起另要求這個 step 觀察到取消完成的 tick 最多晚取消的寫出 1 tick，完成的 tick 也有上限）與 §11.3 第 1 步的走廊清理（`corridorSpaceReleasedAtTheCancel`）；SOURCE 的參與者的 JOIN 改名 `sourceNativeJoin`；schema 3 的寫出與讀回經 `M5CollapseDiskEvidence` |
| `M5CollapseInitChain` | chain：W11（F6-2e-2，spec §12 第 12 點、§6「M5 authority 初始化與遺失判定」；交接清單 F6-2-05），M4 時期的 schema 3 存檔（discovery 非空）第一次以 M5 開服、初始化只建立了一個 ledger 就 crash（`w11`）。不繼承 `M5CollapseRestartChains`、不經它的 crash 骨架（crash 在開服時的 M5 authority 初始化，早於任何 tick；不由收據提交 COLLAPSING）。四個 phase：`w11-setup` 以 production 的路徑建立世界（原艙、M4 的 entropy 與一筆 discovery record `M4_DISCOVERY`、DORMANT 的 NEW 收據）、正常停服；`w11-crash` 開服之前（`beforeStart`）把存檔改成 M4 的形式（journal 以 `M5CollapseDiskEvidence.writeJournal` 換成 schema 3、同一筆收據與 DataVersion；setup 的 M5 建立的兩個空 ledger 移到 phase evidence；discovery 恰為那一筆），裝上 `FIRST_LEDGER_CREATED` 的 crash 點；兩次重啟是專屬的 phase。窗口表的那一列以 `dedicatedRow` 加入 |
| `M5CollapseConvergenceChain` | chain：W12（F6-2e-3，spec §12 第 13 點、§6「checked 寫入失敗的收斂」的 roll-forward、§6.2、§6.4；交接清單 F6-2-06），catalog 配置與 discovery 追加的「atomic move 已完成、讀回失敗」（`w12`）。繼承 `M5CollapseRestartChains`（`throughTheReceipt`、`dormantNewSetup`、`enter`、`retried`、`untilTriggered`；F6-3 Step 0 起 build 到 receipt 與 `crash` 骨架共用 `throughTheReceipt`，原本是 `buildAndRegister` 加手寫的收據），crash phase 另寫：halt 之前要觀察兩次 roll-forward、等兩次退避、由艙外再進入三次（F6-3 Step 0 起多一次：第二次封存之後在第一次的退避長度時進入、不重試，「退避加倍」的證據），`crash` 骨架的 `committed` 之後只等窗口。catalog 的讀回不經 `CheckedNbtFile`，以新的 test mixin `UniverseCatalogStoreReadbackFaultMixin`（注入 `UniverseCatalogStore.write` 裡的 `Readback.read`，`M5TestHooks.CATALOG_READBACK_FAULT`）注入；discovery 的讀回以既有的 `CHECKED_READ_FAULT`（放行一次、失敗一次）在重試之前才裝。F6-3 Step 0 起兩個讀回 fault 的例外字句是「M5 collapse probe 受控（W12）：… 寫出／追加之後的讀回失敗」（`CheckedReadFault` 的四參數建構子；三參數的仍是 F4a 的「讀取 … 失敗」）。restart 用 `M5CollapseDormantChains.restart`（同 W5）。 |
| `M5CollapseUnloadChain` | chain：chunk 卸載的 livelock 防護（H5，`unload`；不經塌縮流程） |
| `M5CollapseTemplateRaceChain` | chain：結構範本快取的同時使用（H6，`h6race`；不經塌縮流程） |
| `M5CollapseProjectionLoad` | restart 在 JOIN 之前載入投影 Controller、觀察 load-sync |
| `M5CollapseDiskEvidence` | 讀磁碟上的權威；allocation 與 projection ledger 經 `dev.quantumchamber.collapse.CollapseLedgerTestAccess`（testmod 的 split-package accessor）用 production 的嚴格 `fromNbt`，格式不符時丟出，不會讀成空的 ledger。F6-2e-2：journal 也在這裡讀寫（`journal`：strict decode 的 `JournalOnDisk`；`writeJournal(file, records[, dataVersion])`：以全新的 `SessionRecoveryState` 寫出 envelope，fixture 的 receipt NBT、W10 的 batch NBT 與 schema 3 的正式檔共用；`expectSchemaThreeOnDisk(run, data, name, expected)`，F6-2e-1 的 `!m5Evidence` 在 schema 3 時恆真，已拿掉）。F6-2e-3：兩個 `writeJournal` 共用一個 private 的寫出；`JournalOnDisk` 帶 DataVersion；`expectSchemaThreeOnDisk` 一般化為 `expectJournalOnDisk(run, data, name, schema, expected)`（回傳讀到的 journal），W11 的 schema 4 斷言也用它。F6-3 Step 0：`expectJournalOnDisk` 失敗時另列兩邊不相等的 session 的完整 record；proof 鍵 `<name>Schema` 保留（由斷言名稱機械地推出，名稱含 Schema 時字面重複，理由在 Javadoc） |

```powershell
& scripts/verification/m5-collapse-probe.ps1               # 全部 chain
& scripts/verification/m5-collapse-probe.ps1 -Only w2,w3   # 只跑指定 chain（RED 用）；以 pwsh -File 呼叫時也接受 "w2,w3"
```

- 每條 chain 建一個新的 owned root `run/m5-collapse-<runId>-<chain>`，每個 phase 一個 JVM：Gradle `runM5Collapse`，也就是 `build.gradle` 的 `m5Collapse` run。這個 run 刻意不帶 `-Dquantumchamber.test.collapseSuspended=all`（M4 recovery 用的全域暫停），probe 也斷言 JVM 參數裡沒有它。
- phase evidence 由 testmod 固定在 `.superpowers/sdd/2026-10-01-m5-collapse-passage/collapse-<nonce>/<phase>/`，不受 `-EvidenceRoot` 影響；彙整在 `-EvidenceRoot` 的 `collapse-run-<runId>.json`。phase evidence 已存在時拒絕執行（禁止重跑）。
- chain 表的每個 phase 標記預期的結束：
  - `stop`：Gradle exit 0、JVM exit code 0、`final.json` 的 status 為 `PASS`（另有 `stoppingSeen`、`stoppedSeen`、`stopRequested`），沒有 `halt.json`。
  - `halt`：JVM 在 crash 窗口寫出 `halt.json`（CREATE_NEW＋force）之後以 `Runtime.halt(77)` 結束，不經正常停止、不存檔，等同 crash。腳本要求：Gradle 非 0、JVM exit code 77（找到 JVM 時先取得 process handle，結束之後以它讀 exit code）、Gradle 輸出有 `finished with non-zero exit value 77`、`halt.json` 的 status 為 `HALT` 而且窗口相符、沒有 `final.json`。窗口沒有到達或斷言失敗時，probe 正常停止並寫 FAIL 的 `final.json`，腳本判 FAIL。
  - halt 必須乾淨（F6-2a）：crash 點的第一次 hit（`hit` 1）、crash 點沒有記下失敗（`crashPointFailure` 為 `none`）、`failures` 是空的，而且停服還沒有開始（F6-2c Step 0）。任何一項不成立時 probe 不當成 crash：status `HALT_REFUSED`（`refused` 列出原因；停服之後是 `stoppingSeen`）、exit 78。腳本、`run-all.ps1` 與 restart 讀回 halt receipt 時（`crashReceiptClean`）也都核對前三項。另外，`SERVER_STOPPING` 一開始（早於 production 的 listener）probe 就移除自己安裝的全部 hook，不經請求停服的停服（例如 crash report 的路徑）也不會再觸發 crash 點。
- 兩種結束都核對：receipt 的 PID、StartTime、startupNonce 與實際的 JVM 相符、標示 testmod runtime；JVM 已結束；`world/session.lock` 可以獨占開啟。同一條 chain 的每個 phase，PID@StartTime 與 startupNonce 都不同。
- 三份表的一致性（F6-2a）：receipt 的 `ending` 必須等於 chain 表的預期結束；receipt 的 `phaseTable`（probe 的整張 phase 表）必須與 `$chains` 的全部 phase 依序相同，任何一邊多出或少了 phase 都判 FAIL。第三份表是 `run-all.ps1` 的 `$expectedCollapse`；run-all 會逐份 receipt 再核對 `phaseTable`，必須等於已核名稱／順序／ending／window 的本次 phases。
- 失敗訊息：主要 exit／receipt 檢查的錯誤訊息附上 `final.json`／`halt.json` 的 status 與 failures（halt 另有 hit、crashPointFailure、refused）；halt 的 phase 先看 `final.json`，所以「窗口沒有到達、斷言失敗而正常停止」直接看得到原因。
- 共用程序管理（F6-3d-2）：`m4-recovery-probe.ps1`、`m5-collapse-probe.ps1` dot-source 小型 `probe-common.ps1`；每個 caller 明確傳入 Context/State，仍各自保留 phase 表、receipt oracle、world/session.lock 檢查。M4 改為以已持有的 handle 判斷退出，不會把仍可列舉的已退出程序物件誤判為 live JVM。
- 逾時：兩個 wrapper 都使用 `-IdleSeconds`（預設 90）及 `-PhaseMinutes`（預設 8）；M4 的總上限維持原本 8 分鐘，新增 idle 預設與 M5 一致。找到 JVM 後，latest.log／stdout／stderr 任一長度變動都重設 idle；total 從 launcher 啟動時計算。逾時仍判 FAIL、保留 root，不可同 root 重跑。
- 終止前同時核對已保存的 PID/handle/StartTime、nonce commandline，以及最新 CIM `CreationDate`（容許小於 1 ms 的時間精度差異）；jstack 取證後再核一次才以原 handle 終止 JVM。JVM 尚未找到時先重新查 nonce，確認當下沒有該 JVM才核對並結束本次 launcher handle；不掃殺子程序、不終止 Gradle daemon。查詢失敗或身分不符就保留程序與診斷，不推定沒有啟動；下一次執行前仍須核對原 root owner。
- 編碼：`-GradleCodePage` 預設目前文化的 OEM code page（此 zh-TW 環境為 950）；launcher 明確設定自己的 console/output encoding，stdout/stderr 依該編碼讀取。server 的 latest.log 固定以 UTF-8 讀取，BOM 優先；不修改機器地區設定。`timeout.json` 的 `encodings` 與正常 `launcher.json` 的 `logEncodings` 記錄來源編碼。
- 診斷：`timeout.json` 保留既有原因、exit、jstack 與最後 20 行，新增 `identityCheck`、`identityBeforeKill`、`discoveryError`、`launcherPid`、`launcherIdentity`、`launcherKilled`、`encodings`。正常 `launcher.json` 新增 `auxiliaryLogs`（classload/latest 各有 source/present/copied）與 `logEncodings`；輔助 log 缺少只記錄，不因此額外 FAIL，必要 receipt/identity/lock/oracle 仍照常守門。Java receipt 與彙整原欄位不變。
- halt 的 `window` 大小寫必須精確相符，錯誤帶 receipt note。entrypoint 失敗時，錯誤附上 latest.log 的 `Could not execute entrypoint` 段（前 80 行及該段其餘 `Caused by:`），保留原本 exit/receipt 判定；log 只當資料，不執行其中內容。

目前的 chain：

| chain | phases | crash 窗口 | restart 開服時的窗口斷言 |
| --- | --- | --- | --- |
| `w1` | `w1-crash`（halt）→ `w1-restart`（stop） | `COLLAPSING_COMMITTED`：live session 選門之後，MEASURED→COLLAPSING 提交之後、返還之前（磁碟上 P 未返還、lease 還在，P 的 playerdata 在走廊） | P 還沒有返還、走廊 space 已重建、沒有保留式 recovery 的請求；allocation、catalog、discovery、projection 都還沒有 U |
| `w2` | `w2-crash`（halt）→ `w2-restart`（stop） | `ALLOCATION_APPENDED`：allocation ledger flush 之後、catalog flush 之前 | catalog 還沒有 U、U 沒有物化、discovery 沒有 U |
| `w3` | `w3-crash`（halt）→ `w3-restart`（stop） | `CATALOG_ALLOCATED`：catalog flush 之後、物化之前 | catalog 恰多 U 一筆（`EAGER_ENABLED`），開服 bootstrap 已物化 U；discovery 沒有 U |
| `w5` | `w5-crash`（halt）→ `w5-restart`（stop） | `DISCOVERY_APPENDED`：discovery 追加之後、投影之前 | catalog 有 U、已物化、discovery 已有 U |
| `w4` | `w4-crash`（halt）→ `w4-restart`（stop） | `PROJECTION_CELL_WRITTEN`：第一次寫入剛寫完 Controller 那一格；halt 之前刻意把 U 存檔，磁碟上是寫到一半的投影（raw MCA 確認 Controller 在、最後一格還沒寫） | projection ledger 仍是 PENDING、Controller 在磁碟上；JOIN 之前以 probe 的 ticket 載入投影 chunk（之前沒有載入；剛載入時是 ORIGIN、power 未初始化、load-sync 在佇列），load-sync（CONSUMED）之後是 inert 的 PROJECTION、沒有 log 提到它的座標、不受保護 |
| `w4b` | `w4b-crash`（halt）→ `w4b-restart`（stop） | `DESTINATION_CHECKPOINT`：投影寫完並驗證、目的 chunks 的原生存檔 checkpoint 之前 | projection ledger 仍是 PENDING，磁碟上沒有投影方塊 |
| `w6` | `w6-crash`（halt）→ `w6-restart`（stop） | `PROJECTION_COMPLETE`：projection ledger 寫入 COMPLETE 之後、PASSAGE_READY 之前 | projection ledger 是 COMPLETE、Controller 在磁碟上；JOIN 之前載入（同 `w4`：本 JVM 由磁碟載入、辨識），辨識為 inert 的 PROJECTION，不變量 cell 受保護、interior 不受 |
| `w6x` | `w6x-crash`（halt）→ `w6x-restart`（stop） | `PROJECTION_REPAIRED`（EXISTING 再造訪）：REPAIR 寫了格之後、checkpoint 之前 | catalog 不變；磁碟上被改壞的 shell 仍是玻璃、interior 的金塊標記在 |
| `degraded` | `deg-setup`（stop）→ `deg-restart`（stop） | 不是 crash 窗口：開服時 projection ledger 遺失（P-DEGRADED 的跨 JVM 版本）。setup 提交 COLLAPSING 的同一個 tick 在 U 的投影 Controller 正上方放紅石塊（不觸發更新，refresh witness）、正常停服，restart 開服前移走 ledger | 初始化判定 LOST（ERROR 一則，`AUTHORITY_CORRUPT`）、本 instance 不提交新的 COLLAPSING、投影保護索引退化；ledger 不存在、interior 的金塊標記與紅石塊在磁碟上；剛載入時 WasPowered 為 false，CONSUMED 之後為 true（`refreshedThisInstance`：refresh 越過了提早 return） |
| `unload` | `unload-takeback`（stop）→ `unload-shutdown`（stop） | 不是 crash 窗口：chunk 卸載的 livelock 防護（H5，spec §4 H5；根因見 M5 implementation note 的 F6-2b 一節）。takeback：overworld 的 C1 形成殭屍（卸載工作還在佇列時被另一個 ticket 取回同一個 holder），refCount 歸零之後放金塊標記、移除全部 ticket，holder 照常卸載 | 開服時以 raw MCA 讀回 C1 的標記（`takenBackChunkSavedOnDisk`，結果另寫 `marker-on-disk.json`）；之後 C2 形成殭屍、讀檔保留到停服開始之後，2 tick 後停服，必須正常停服（修正前在這裡 livelock，由逾時處置判 FAIL） |
| `w7` | `w7-crash`（halt）→ `w7-restart`（stop） | `CROSSED_COMMITTED`（spec §12 W7）：兩人，選門者是清單的第二位（收據以 `dormantNewReceiptSelectedByTheSecond` 建立，`selectorIsTheSecondParticipant`：驗證選門者由收據推導、不依清單順序）。PASSAGE_READY 之後，以 probe 的 ticket 讓 U 在原艙附近（半徑 view distance＋2）都生成到 FULL（step `universeGenerated`），再原生存檔一次（`nativeSaveDuringThePassage`，模擬跨越之前有過一次 autosave：passable 的門、PASSAGE／15 的 Controller、兩人在來源世界的 playerdata 都在磁碟上）；選門者越過中線，Crossed 的寫入讀回確認的那個 tick 結束時 halt（`HaltAt.TICK_END`）。Crossed 確認的那一刻（`commitRollForward` 的回傳點、production 存檔之前）另記選門者的 playerdata（halt receipt 的 `atWindow`），halt 時斷言那時還不在 U（`selectorPlayerDataNotInTheUniverseAtTheWindow`，F6-2d Step 0：分辨「確認之後才存」與「確認之前就存」，只看 halt 時的磁碟分不出來）。**halt 之前不存檔**（F6-2c fix round 1）：選門者的 playerdata 在 U，只靠 production 在 Crossed 確認之後的存檔（spec v5.7 §10.3） | record 是 PASSAGE_READY、Crossed＝[選門者]、與 halt 當下相同（`recordKeptAcrossTheRestart`）；磁碟上的門 passable、Controller 是 PASSAGE；選門者的 playerdata 在 U（`selectorPlayerDataInTheUniverse`，目標斷言）、另一位在來源世界（`othersPlayerDataInTheSource`） |
| `readycommit` | `readycommit-crash`（halt）→ `readycommit-restart`（stop） | `READY_COMMITTED`（F6-2-16）：COLLAPSING→PASSAGE_READY 的提交讀回確認時（門改為 passable 之前）halt；halt 之前原生存檔（PREPARE 的 sealed 量子膜與艙內的參與者在磁碟上） | record 是 PASSAGE_READY、沒有人跨過；磁碟上的門是 sealed 量子膜 |
| `terminaldoor` | `terminaldoor-crash`（halt）→ `terminaldoor-restart`（stop） | `PASSAGE_TERMINATED`（F6-2-13）：PASSAGE_READY 時原生存檔，再拿掉紅石塊，(d) 的 checked 終局讀回確認時（改門之前）halt | journal 沒有這個 session（`terminatedOnDisk`）；磁碟上的門 passable、Controller 是 PASSAGE |
| `crossedpending` | `crossedpending-crash`（halt）→ `crossedpending-restart`（stop） | `CROSSED_UNCONFIRMED`（F6-2-17）：journal 的寫出受控失敗，參與者已傳送到 U、Crossed 的寫出沒有確認（ROLL_FORWARD_PENDING）的那個 tick 結束時 halt（`HaltAt.TICK_END`：寫入沒有確認時 production 不存 playerdata，halt 時磁碟上仍在來源世界，`playerDataNotInTheUniverseAtHalt`）；不存檔 | record 是 PASSAGE_READY、Crossed 是空的；參與者的 playerdata 仍在來源世界 |
| `trr` | `trr-crash`（halt）→ `trr-restart`（stop） | `RECOVERY_SEALED`（F6-2-12）：兩人。PASSAGE_READY 之後原生存檔一次（跨越之前，兩人的 playerdata 都在來源世界；H6 起不像 `w7` 那樣先讓 U 在原艙附近生成，所以 restart 時兩個世界同時生成原艙附近），選門者照常跨過（production 在他的 Crossed 確認時存下 playerdata，在 U），另一位的原生移動往 U 與回滾都被拒（`FAILED_RECOVERY_REQUIRED`），PASSAGE_READY→SEALED(TRR) 的寫入讀回確認時 halt；跨越之後 probe 不存檔 | record 是 SEALED(TRR)、Crossed＝[選門者]、RecoveryRequired＝另一位，與 halt 當下相同；選門者的 playerdata 在 U（`selectorPlayerDataInTheUniverse`）、另一位在來源世界（`othersPlayerDataInTheSource`） |
| `trrpending` | `trrpending-crash`（halt）→ `trrpending-restart`（stop） | `RECOVERY_REJECTED`（F6-2-12 的 pendingRecovery）：原生移動往 U 與回滾都被拒，這個 session 寫成 SEALED 的 put 一律被拒；第一次被拒（ERROR 一則、通道在記憶體內關閉）之後，退避期過後的重試又被拒時 halt | record 是 PASSAGE_READY、沒有 RecoveryRequired；被拒的 ERROR 只在前一個 JVM 的 log（halt receipt 的 `atHalt.recoveryError`） |
| `h6race` | `h6race-starts`（stop） | 不是 crash 窗口：結構範本快取的同時使用（H6，spec §4 H6；根因見 M5 implementation note 的 H6 Step 0 一節）。物化一個 U，兩個世界在同一個呼叫裡把九種 jigsaw 結構的 start chunk 推到 `STRUCTURE_STARTS`，都必須完成、兩邊的 structure start 相同，之後正常停服（修正前在第一個結構 CME、停服卡住，由逾時處置判 FAIL；見下方 `h6race`） | 沒有 restart phase |
| `w8` | `w8-crash`（halt）→ `w8-restart`（stop） | `DORMANT_STEP`（spec §12 W8，F6-2-02）：參與者先進入艙內，再寫 DORMANT 的 NEW 收據、原生存檔（playerdata 在艙內）；執行期間寫入的 session 第一次觀察只記下狀態、不觸發，40 tick 都沒有提交（`notCommittedWithoutAnEdge`），之後裝上 crash 點，塌縮流程下一次處理這個 DORMANT（`CollapseService.step` 的開頭）時 halt | record 是 DORMANT（MEASURED）的收據 exact（`restartedDormant`、`dormantAtRestart`），也與 halt 當下記下的摘要相同（`recordKeptAcrossTheRestart`，F6-2d-2 Step 0）；還沒有配置任何東西（allocation、catalog、discovery、projection 都沒有 U） |
| `w9` | `w9-crash`（halt）→ `w9-restart`（stop） | `MATERIALIZE_SEALED`（spec §12 W9，F6-2-03）：裝上 U 的物化失敗（`MATERIALIZE_FAULT`），參與者由艙外進入 → COLLAPSING → RESOLVE 物化失敗 → §8.3：catalog 的這筆改為 DISABLED → SEALED(MATERIALIZE_FAILED) 的寫入讀回確認時（`commitRollForward` 的回傳點）halt | record 是 SEALED(MATERIALIZE_FAILED)、與 halt 當下相同（`materializeFailedAtRestart`、`recordKeptAcrossTheRestart`）；catalog 恰多 U 一筆而且是 DISABLED（`catalogDisabledOnce`）、開服 bootstrap 沒有物化它（`bootstrapSkippedTheDisabled`）、開服沒有停止（`serverStartedWithTheDisabled`） |
| `w9io` | `w9io-crash`（halt）→ `w9io-restart`（stop） | 同 `w9`（W9 的變體 (a)：差別在 restart） | 同 `w9` |
| `w9cd` | `w9cd-crash`（halt）→ `w9cd-restart`（stop） | `CATALOG_DISABLED`（W9 的變體 (b)）：同 `w9` 的 crash，§8.3 的 DISABLED 寫入讀回確認時（`changeCatalogAvailability` 的回傳點、SEALED 之前）halt | record 是 COLLAPSING（`restartedCollapsing`），與 halt 當下記下的摘要逐欄位相同（`recordKeptAcrossTheRestart`，F6-2d-2 Step 0）；catalog 是 DISABLED（`catalogDisabledOnce`、`bootstrapSkippedTheDisabled`、`serverStartedWithTheDisabled`） |
| `unreadable` | `unreadable-crash`（halt）→ `unreadable-restart`（stop） | `SEALED_STEP`（F6-2-07）：收據之後裝上 discovery 讀取的 IO 失敗（`CHECKED_READ_FAULT`，一次）→ 參與者由艙外進入 → RESOLVE 讀 discovery 失敗 → SEALED(AUTHORITY_UNREADABLE)（`sealedUnreadable`；allocation、catalog、物化都已完成，恰一則「只在重啟之後重試」的 WARN，`oneRestartOnlyWarn`）→ 參與者離開、退避期（205 tick）過後再進入 → 40 tick 同一個 instance 內不重試（`notRetriedInTheSameInstance`）→ 裝上 crash 點，塌縮流程下一次處理這個 SEALED 時 halt | record 是 SEALED(AUTHORITY_UNREADABLE)、與 halt 當下相同（`unreadableAtRestart`）；catalog 有 U、開服 bootstrap 已物化（`bootstrapMaterializedEagerEnabled`）；discovery 沒有 U（`notYetDiscovered`） |
| `w8late` | `w8late-crash`（halt）→ `w8late-restart`（stop） | `DORMANT_STEP`（H7，spec v5.9 §7.1、§4 H7）：crash 同 `w8` | 同 `w8`；之後不預先載入原艙附近（見下方 H7 的說明） |
| `unreadablelate` | `unreadablelate-crash`（halt）→ `unreadablelate-restart`（stop） | `SEALED_STEP`（H7 的 SEALED 版，§11.2）：同 `unreadable` 的 crash，裝上 crash 點之前另在參與者在艙內時原生存檔（`savedInside`：`insideWhenSaved`、`nativeSaveInside`） | 同 `unreadable`；之後不預先載入原艙附近 |
| `waitinglate` | `waitinglate-crash`（halt）→ `waitinglate-restart`（stop） | `DISCOVERY_APPENDED`（H7 的 WAITING 版，§7.3）：同 `w5` 的 crash，只是收據的原生存檔之前把 spawn chunks 的半徑改為 0（level.dat 帶著它） | 同 `w5`；開服時原艙附近沒有載入（`chamberNotLoadedAtStart`） |
| `waitingdoor` | `waitingdoor-crash`（halt）→ `waitingdoor-restart`（stop） | `READY_HELD`（F6-2-08，F6-2d-2 B1）：DORMANT 的 NEW 收據之後裝上 PASSAGE_READY 的提交暫緩（`READY_HOLD`）與 crash 點，參與者由艙外進入 → COLLAPSING → RESOLVE → PREPARE；準備完成之後 `CollapseService.ready` 被暫緩、原艙門是 sealed 量子膜的那一刻 halt（`CollapseReadyHoldMixin`），halt 之前原生存檔 | record 與 halt 當下相同（COLLAPSING，`recordKeptAcrossTheRestart`）、catalog 有 U 而且開服 bootstrap 已物化、discovery 有 U、projection COMPLETE；磁碟上（raw MCA）的原艙門是 sealed 量子膜（窗口列的 `withDoorAtStart(SEALED_MEMBRANE)`，`doorAsExpectedAtStart`；F6-2e Step 0 之前是 `withDisk` 的 `sealedDoorOnDiskAtRestart`）、參與者的 playerdata 在來源世界（`playerDataInTheSourceWorld`） |
| `preparedoor` | `preparedoor-crash`（halt）→ `preparedoor-restart`（stop） | 同 `waitingdoor`（F6-2-10：差別在 restart） | 同 `waitingdoor` |
| `sealclose` | `sealclose-crash`（halt）→ `sealclose-restart`（stop） | `UNREADABLE_SEALED`（F6-2-09，F6-2d-2 B2）：原艙註冊之後參與者在艙外照一般方式開門（`openedBeforeTheReceipt`），收據的原生存檔之後裝上 discovery 讀取的 IO 失敗（`CHECKED_READ_FAULT`，一次），參與者由艙外進入 → RESOLVE 讀 discovery 失敗 → COLLAPSING→SEALED(AUTHORITY_UNREADABLE) 的寫入已確認、`sealCommitted` 排入關門之前 halt（halt 之前不存檔）；halt 之前 `unreadableOnDiskAtHalt`、`catalogEagerOnDiskAtHalt`、`noDiscoveryAtHalt`，磁碟上的門是一般開門（`plainOpenDoorOnDiskAtHalt`） | record 仍是 SEALED(AUTHORITY_UNREADABLE)（`unreadableAtRestart`），與 halt 當下相同；catalog 有 U、開服 bootstrap 已物化、discovery 沒有 U；磁碟上的門是一般開門（`withDoorAtStart(PLAIN_OPEN)`） |
| `sealdoorway` | `sealdoorway-crash`（halt）→ `sealdoorway-restart`（stop） | `UNREADABLE_SEALED_DOORWAY`（F6-2-09）：同 `sealclose`，只是門維持關著，收據之前在門口 local (3,1,0) 放一座不受重力的盔甲座（`standInTheDoorwayBeforeTheReceipt`）；halt 之前磁碟上的門關著（`closedDoorOnDiskAtHalt`）、記憶體裡門口有 entity（`doorwayOccupiedAtHalt`） | 同 `sealclose`；磁碟上的門關著（`withDoorAtStart(CLOSED)`） |
| `sealmembrane` | `sealmembrane-crash`（halt）→ `sealmembrane-restart`（stop） | `PROJECTION_SEALED`（F6-2-11，F6-2d-2 B2）：收據之後裝上 U 的第一次投影寫入失敗（`PROJECTION_WRITE_FAULT`，FIRST_WRITE、一次），參與者由艙外進入 → PREPARE 的第一個 tick 套用 sealed 量子膜 → 投影寫入失敗 → COLLAPSING→SEALED(PROJECTION_FAILED) 的寫入已確認時 halt（`ProjectionWriteFaultMixin` 生效的那一次 `PROJECTION_REPAIRED` 不會被呼叫，所以窗口在 SEALED 的提交）；halt 之前 `projectionSealedOnDiskAtHalt`、`projectionWriteFailedOnce`、`projectionPendingAtHalt`（`CollapseService.project` 在寫入之前寫下 PENDING）、參與者在艙內，原生存檔之後 `sealedDoorSavedAtHalt` | record 仍是 SEALED(PROJECTION_FAILED)（`projectionFailedAtRestart`），projection ledger 仍是 PENDING（`projectionStillPending`），磁碟上的門是 sealed 量子膜（`withDoorAtStart(SEALED_MEMBRANE)`；不成立就 FAIL）、參與者的 playerdata 在來源世界 |
| `sealmembranejoined` | `sealmembranejoined-crash`（halt）→ `sealmembranejoined-restart`（stop） | 同 `sealmembrane`（F6-2-11 的變體 (ii)：差別在 restart；兩個變體是兩條 chain 共用一列） | 同 `sealmembrane` |
| `w10` | `w10-crash`（halt）→ `w10-restart`（stop） | `M4_RECEIPT_STEP`（spec §12 W10，F6-2-04，F6-2e-1）：同一份 journal 的三筆 M4 時期收據——Nether 第一座原艙上真入場的 live session 經 ledger 選 NEW 門（非 DORMANT：參與者在走廊、有 lease；`liveNetherNewReceipt`）、Nether 第二座原艙的 DORMANT SOURCE、End 的 DORMANT NEW（不蓋艙）；原生存檔之後把 journal 換成 schema 3（`schemaThreeJournalWritten`），塌縮流程第一次處理其中任何一筆之前 halt（halt 之前仍是 schema 3，`schemaThreeJournalAtHalt`；NEW 的參與者的 playerdata 在走廊） | 磁碟上的 journal 仍是 schema 3、三筆 exact（`schemaThreeJournalAtStart`、`receiptsKeptAcrossTheRestart`）；NEW 沒有 runtime、attach 已重建走廊 space 並請求保留式 recovery（`recoveryRequestedByTheAttach`）；什麼都還沒有配置（`nothingAllocatedAtStart`） |
| `w11` | `w11-setup`（stop）→ `w11-crash`（halt）→ `w11-unreadable`（stop）→ `w11-restart`（stop） | `FIRST_LEDGER_CREATED`（spec §12 W11，F6-2-05，F6-2e-2）：開服之前把 setup 的存檔改成 M4 時期的形式（journal schema 3、ledger 都不存在、discovery 非空：`setupJournalSchemaFour`、`setupLedgersEmpty`、`m5LedgersRemovedBeforeStart`、`schemaThreeJournalBeforeStart`、`m4DiscoveryBeforeStart`）；開服時 M5 authority 初始化（`CollapseAuthorities.examine`）建立 allocation ledger（`CREATED`）之後、建立 projection ledger（`NOT_CREATED`）之前 halt（`CollapseAuthoritiesCrashWindowMixin`，第二次 `createIfAbsent` 之前，detail 是 `M5TestHooks.LedgerCreation`）；halt 之前只有空的 allocation ledger（`firstLedgerCreatedAtHalt`）、沒有 projection ledger（`secondLedgerAbsentAtHalt`）、journal 仍是 schema 3（`schemaThreeJournalAtHalt`）、discovery 沒有被碰過（`discoveryUntouchedAtHalt`） | `w11-unreadable`：開服之前確認磁碟與 crash 當下相同，裝上 allocation ledger 讀取的 IO 失敗（一次）；開服時既有的 ledger 沒有被重寫（`existingLedgerKept`）、缺少的 projection ledger 沒有被建立（`missingLedgerNotCreatedOnTheReadFailure`）、初始化失敗是 IO 不是遺失（`initializationFailedOnTheRead`、`readFailureNotTreatedAsLoss`），停服之後 journal 仍是 schema 3（`schemaThreeJournalAfterTheFailedStart`）。`w11-restart`：開服之前磁碟仍與 crash 當下相同；開服時不被判為遺失（`missingLedgerNotTreatedAsLost`：`allocation=LOADED（0 筆），projection=CREATED（0 筆）`、沒有初始化失敗）、既有的 ledger 沒有被重寫、補建空的 projection ledger（`missingLedgerCreated`）、journal 仍是 schema 3（`schemaThreeJournalAtStart`）；之後參與者 JOIN 在艙外、由艙外進入，COLLAPSING 的 checked 提交是開服之後的第一次寫入、journal 在這時升為 schema 4（`schemaFourAtTheFirstCheckedWrite`；每個 tick `journalUpgradedOnTheFirstWrite`），之後照 `M5CollapsePassage` 到 READY、跨越、(b) 終局，discovery 是 M4 的那一筆之後恰多 U 一筆（`End.withEarlierDiscovery`，`destinationDiscoveredAfterTheEarlier`） |
| `w12` | `w12-crash`（halt）→ `w12-restart`（stop） | `DISCOVERY_CONVERGED`（spec §12 W12，F6-2-06，F6-2e-3；`CollapseAuthoritiesCrashWindowMixin` 在 `appendDiscovery` 的回傳點，`DISCOVERY_APPENDED` 之後派發）：DORMANT 的 NEW 收據之後裝上 catalog 的讀回失敗 → 由艙外進入 → COLLAPSING → RESOLVE 第 2 步的 catalog 寫出讀回失敗 → SEALED(ALLOCATION_IO_FAILED)：注入恰一次、磁碟上已有 U（`catalogLandedOnDisk`）、current 保留 U 而且 dirty、flushed 沒有 U（**`catalogRolledForward`**）、沒有物化（沒有 world、沒有 storage 目錄，**`notMaterializedBeforeTheConfirmation`**）；觀察 40 tick 仍是如此（`catalogStillRolledForward`、`stillNotMaterialized`、`sealedKept`），之後退避期到由艙外進入為止的每個 tick 也是（`catalogRolledForwardInTheBackoff`、`notMaterializedInTheBackoff`，F6-3 Step 0；record 也與封存時相同：`sealedKeptInTheBackoff`，F6-3c-1；之後只隔重試的那一個 tick，production 那個 tick 只做 SEALED→COLLAPSING，RESOLVE 在下一個 tick）→ 退避期（`CollapseBackoff.INITIAL_TICKS`＋5）過後裝上 discovery 的讀回失敗、再進入 → 重試（基底的 `retried`：SEALED(ALLOCATION_IO_FAILED) 的重試 INFO 恰一則、10 tick 內，`retriedOnTheCatalog`）→ catalog 收斂（同一個 U、恰多 1 筆、收斂之後才物化：`catalogConvergedBeforeTheMaterialization`；物化之後同一個 storage 目錄存在：`storageExistsAfterTheMaterialization`，「沒有物化」的路徑的 positive control）→ discovery 追加的讀回失敗 → 再次 SEALED(ALLOCATION_IO_FAILED)（磁碟上已有 U 一筆：`discoveryLandedOnDisk`）→ 第一次的退避長度時先由艙外進入一次，40 tick 都不重試（**`notRetriedBeforeTheDoubledBackoff`**，F6-3 Step 0），離開 → 加倍的退避期（2×`INITIAL_TICKS`＋5）過後裝上 crash 點、再進入（第二次封存之後到這次進入為止，這 40 tick 之外的每個 tick 也還沒有第二次重試、record 與第二次封存時相同：**`notRetriedInTheDoubledBackoff`**，F6-3c-1；退避一到期就重試、不等邊緣時失敗在這裡或 `sealedKeptInTheBackoff`，不再是 step `halt` 的 stepBounded） → 重試（**`retriedAgainAfterTheDoubledBackoff`**：重試的 INFO 共 2 則、10 tick 內）→ RESOLVE 第 4 步先以 current 收斂、查到既有的 record 時 halt（**`landedRecordKeptByTheConvergence`**：FOUND、磁碟上恰為已落地的那一筆；`retriedTwiceBeforeTheHalt`：重試的 INFO 共 2 則；`sameUniverseBeforeTheRestart`）。三次由艙外進入的 server tick 記在 proof（`reenteredAfterTheBackoffTick`、`reenteredBeforeTheDoubledBackoffTick`、`reenteredAfterTheDoubledBackoffTick`）。每個 tick（收據之後）`passage.invariants` | 窗口表 `Resolved.DISCOVERY`、門關著（同 W5），另 `landedRecordKeptAcrossTheRestart`（開服時 discovery 仍恰為那一筆）；之後 RESOLVE 只查到既有的 record → PASSAGE_READY → 跨越 → (b) 終局（discovery 恰一筆 U） |

`w2`、`w3`、`w5`、`w4`、`w4b`、`w6` 的 crash phase 相同：fresh 世界蓋原艙（Controller 在 (8,70,8)、朝北）、連線參與者 P 並移到艙外，寫 DORMANT 的 NEW 收據（P 已返還、沒有 lease），原生存檔之後裝上 crash 點，P 由艙外進入觸發塌縮，RESOLVE 或 PREPARE 走到窗口時 halt。`w6x-crash` 先以同樣的方式塌縮到 PASSAGE_READY（U 的投影 COMPLETE），拿掉 Controller 上方的紅石塊讓通道以 (d) 來源艙沒有供電結束，P 移到艙外、恢復供電；之後把 U 的投影改壞一格 shell（玻璃）、在 interior 放金塊標記，寫 DORMANT 的 EXISTING 收據（同一個 U）、原生存檔，P 由艙外進入，PREPARE 以 REPAIR 修好那一格之後、checkpoint 之前 halt。

`w1-crash` 是 live session（比照 M4 recovery probe 的 build／arm）：P 在艙內，以真實的 LOW→HIGH 供電與 Buff 啟動，SUPERPOSITION、358 扇側門發布之後原生存檔（P 的 playerdata 存在走廊），P 以原生互動選一扇 NEW 候選門；下一個 tick 塌縮流程提交 MEASURED→COLLAPSING，`SessionRecoveryState.commitRestore` 讀回確認時 halt。`deg-setup` 先走 `w6x-crash` 的前半段（U 的投影 COMPLETE、通道以斷電結束），在 U 的 interior 放金塊標記，寫 DORMANT 的 EXISTING 收據、原生存檔，P 由艙外進入，看到 flushed COLLAPSING 的同一個 tick 放上 refresh witness、正常停服（RESOLVE 在下一個 tick），所以停服時 P 在艙內。

restart phase 讀回 crash phase 的 `halt.json` 與 `receipt.nbt`（crash 前的 MEASURED 收據），之後 P 真 JOIN（在艙外）、RESOLVE、P 進入艙內、PASSAGE_READY（門 passable、比較器 15、投影 COMPLETE）、P 越過門板中線到 U、(b) 全員都已跨過的終局。投影的 chain 另斷言 PREPARE 怎麼完成（「準備完成」INFO 的模式與格數，READY 時以 raw MCA 確認 checkpoint 已存下）：`w4`、`w4b` 照第一次寫入重寫；`w6` 修復 0 格；`w6x` 再修復那一格、interior 的標記保留。`w1-restart` 的 P JOIN 在走廊、被 recovery 攔截，不經請求就返還到來源世界，清 lease、space 釋放（SETTLED）之後才 RESOLVE；JOIN 之後超過 100 tick 仍在走廊就判為被困住（`notTrappedInTheCorridor`）。`deg-restart` 讀回 `deg-setup` 的 `final.json`：投影 Controller 載入後走 foreign 的分支（索引不認得它；退化的保護另加同位置的不變量 cell），RESOLVE 進 SEALED(AUTHORITY_CORRUPT)（永久原因的 ERROR 一則、沒有 PREPARE），interior 沒有被重寫、ledger 沒有被重建（停服之後也是），P JOIN 在艙內、照一般方式開門，record 仍是 SEALED。spec §12 的四件事是共同斷言，終局由 `M5CollapsePassage.expectEnd` 一次斷言（退化的 chain 也用它，參數不同）：

- 同一個 UniverseId：journal 的 Destination、allocation entry、catalog、discovery（`onlyTheDestinationDiscovered`）、projection entry 與 ACTIVE 的 world key 全部相同；每個 tick 都斷言 catalog 只出現 Destination 的 UniverseId。
- catalog 最多只多 1 筆：NEW 恰多 1 筆，EXISTING 不變。
- 沒有重抽：候選的 context、ledger、selection 與 crash 前的收據 exact 相同，allocation ledger 恰一筆這個 token。
- 沒有人被困住：JOIN 之後參與者在來源世界或 U（`w1` 返還之前可以在走廊），之後到 PASSAGE_READY、跨越成功、跨越的那個 tick 結束時 record 仍在而且 Crossed 恰為每位參與者各一次（`crossedRecorded`）、通道以 (b) 終局；`degraded` 是參與者照一般方式開門、在來源世界。
- 另外（F6-2a）：這個 session 從 `onInitialize` 起沒有任何 ERROR（`noSessionError`；`degraded` 恰為永久原因那一則，`noFurtherSessionError`；`trr` 的 restart 開服時就是永久原因 SEALED，恰為開服時的提醒那一則，`permanentSealedRemindedOnceAtStartup`，H9 (b)，見下方 `trr`），非退化的 chain 沒有「M5 authority 初始化失敗」（`noAuthorityInitializationFailure`）。

通道與終局的 chain（F6-2c，`M5CollapsePassageChains`）：crash phase 與 `w2` 等相同地從 DORMANT 的 NEW 收據開始（參與者由艙外進入 → COLLAPSING → RESOLVE），之後依窗口推進到 PASSAGE_READY 或通道期間的那一刻。restart 的開服檢查走窗口表（`expectAtRestart`：record 的狀態是這一列的 `stateAtHalt`，PASSAGE_READY 與 SEALED 另斷言 Crossed 是 `crossedAtHalt`；終局已落盤時改斷言 journal 沒有這個 session），另比對 record 的塌縮欄位與 halt 當下相同（F6-2d-2 Step 0 起由窗口表的列以 `withRecordKept` 宣告、`expectAtRestart` 斷言）。之後依窗口：

- `w7`、`readycommit`、`crossedpending`、`trrpending`（spec §12 的 PASSAGE_READY 列）：第一個 tick checked 終局（「開服時仍是 PASSAGE_READY 的量子通道已結束」INFO 一則，`passageEndedAtStartup`、`endedOnTheFirstTick`）；終局的那個 tick 還沒有改門（`doorUnchangedOnTheEndTick`，F6-2d-1 由 `notYetOpenOnTheEndTick` 改名：終局的那個 tick 門與開服時相同。開服時門已是一般開門（逐步存檔，receipt 記下 `doorPlainAtStart`）時，改為斷言它在終局的那個 tick 仍是一般開門（F6-2d Step 0：原本這時恆真）；兩種時序都以同一個名稱斷言，具名斷言的集合不隨時序變動，spec review M-3），下一個 tick 一般開門（`plainOpenOnTheNextTick`；開服時已是一般開門時是「維持」，沒有正規化可驗，失敗訊息帶 `doorPlainAtStart`）；終局之後比較器依 presence NONE 重新評估為 IDLE／3（`comparatorReevaluated`，R2 M5：開服時存下的 PASSAGE／15 不保留），registry 的 power state 是 POWERED。之後參與者 JOIN：`w7` 的兩人在同一個 tick JOIN（step `join`：已跨過的選門者在 U（`fixture.joinInTheUniverse`）、`joinedInTheUniverse`，沒跨過的另一位在來源世界的艙內（`fixture.joinInTheSourceWorld`）；H6 之後改回，見下）；其餘 chain 的參與者在來源世界（`readycommit` 在艙內）；spec §12 的終局斷言（`End.inTheSourceWorld`，`w7` 的選門者 `placed` 在 U）。`w7` 另斷言沒有殘留（`noRuntimeLeft`、`noSourceTicketLeft`、`noDestinationTicketLeft`、`notReturning`），沒跨過的人照一般方式關門，同一個 server 內以真實的 LOW→HIGH 供電與 Buff 開新 session（`newSessionInTheSameServer`：checked ARMING、新的 session UUID、參與者只有他）。
- `terminaldoor`：Controller 的 load-sync 刷新（presence NONE、門帶著量子膜）排入找不到所屬 session 的量子膜的正規化（INFO 記下「下一個 tick（tick N）」，`ownerlessQueuedByTheLoadSync`），比較器重新評估為 IDLE／3；tick N 門一般開門、INFO「已正規化為一般開門」（`ownerlessNormalizedOnTheNextTick`）。
- `trr`：同 `w7`，兩人在同一個 tick JOIN（step `join`）：已跨過的選門者在 U（`joinedInTheUniverse`），沒跨過的那位（無法回滾、RecoveryRequired 的那位）在來源世界的艙內（跨越之前存的位置）→ 沒跨過的那位在艙內（可重試的原因在這時就會重試）→ 觀察 40 tick：record 一直與開服時相同（`sealedUnchanged`），沒有「SEALED 重試」的 INFO、也沒有這個 session 的 WARN（`trrNotRetried`），presence 是 COLLAPSE、比較器 ARMED／11 → 沒跨過的那位從艙內照一般方式開門（`doorOpensNormally`，record 仍相同）→ spec §12 的終局斷言（選門者 `placed` 在 U，另一位在來源世界）。終局斷言的 log 部分（H9 (b)，spec v5.10 §11.2「永久原因」；F6-2d-2 spec review 的 M-2）：這個 session 從 `onInitialize` 起的 ERROR 恰為塌縮流程開服時的提醒那一則（「開服時的提醒：session 仍是 SEALED(TRANSFER_RECOVERY_REQUIRED)，永久原因，需要管理員處理…」，以 `M5GameTestSupport.STARTUP_SEALED_REMINDER` 比對，F6-2d-2 B1 起另比對 `SEALED(TRANSFER_RECOVERY_REQUIRED)` 與「需要管理員處理」（`End.withStartupReminder(new End.Reminder(SealedReason.TRANSFER_RECOVERY_REQUIRED))`，F6-2d-2 B2a 起 `Reminder` 在 `restart` 建立 phase 時建立）；`permanentSealedRemindedOnceAtStartup`，取代 `noSessionError`）。crash 在 SEALED 的寫入確認與進入時的 ERROR 之間，兩個 JVM 都沒有進入時那一則，所以 H9 之前這裡斷言的是沒有 ERROR。窗口表裡開服時就是 SEALED 的列只有 `RECOVERY_SEALED`（永久原因）、`MATERIALIZE_SEALED` 與 `SEALED_STEP`（只在重啟之後重試，屬可重試的原因，沒有提醒），所以只有 `trr-restart` 有這一則；`deg-restart` 是執行期間才進入 SEALED(AUTHORITY_CORRUPT)，仍只有進入時那一則。

`w7`、`trr` 的 restart 同時 JOIN（H6）：兩人在同一個 tick 分別 JOIN 在 U 與來源世界時，兩個世界在 restart 一開始同時生成原艙附近（U 以來源世界的 chunk generator 與 seed 建立，兩邊在同一個座標生成同一個結構）。F6-2c fix round 1 時 `trr` 的 restart 因此多次撞上原版 worldgen 的 `ConcurrentModificationException`（`StructureTemplate$PalettedBlockInfoList.getAllOf` 的 HashMap，chunk (12,11) 的 `structure_starts`，「Exception generating new chunk」），之後停服卡住、由逾時處置結束；當時暫時改成分開 JOIN（先讓沒跨過的人 JOIN、等來源世界的 chunk 生成停下，才讓已跨過的人 JOIN 在 U，`ce943f7`），並在跨越之前讓 U 生成並存檔（`universeGenerated`、`saved`）。這個 CME **已由 H6 修正**：production mixin `PalettedBlockInfoListConcurrentCacheMixin` 把快取換成 `ConcurrentHashMap`（M5 spec §4 H6；根因見 M5 implementation note 的 H6 Step 0 一節，回歸是下方的 `h6race` 與 JUnit 的 `StructureTemplateCacheConcurrencyTest`）。所以兩條 chain 改回同一個 tick JOIN，分開 JOIN 的步驟（`sourceSettled`、`joinCrossed`）已拿掉；`trr` 的 crash phase 也不再讓 U 預先生成（restart 時兩個世界同時生成原艙附近，是 H6 的真實情境；restart 的斷言不依賴 U 預先生成），`w7` 保留 `universeGenerated` 與 `saved`（restart 時 U 的 chunk 由磁碟載入）。F6-2d-2 的 `trr` restart（`710ef52f…`）另撞上一次原版 worldgen 的 `NullPointerException`（`"facing" is null`，`JigsawBlock.rotate` ← `StructureTemplate.getInfosForBlock`）：`DirectionTransformation.map` 以 lazy init 建表，兩個世界同時第一次用同一個方向轉換時讀到還沒填完的表，之後同樣停服卡住、由逾時處置結束。這個 race **已由 H8 修正**：production mixin `DirectionTransformationEagerMappingsMixin` 在 class 初始化時建好每個轉換的表（M5 spec §4 H8；盤點與根因見 M5 implementation note 的 H8 一節，回歸是 JUnit 的 `DirectionTransformationMappingsTest`）。它只發生在 JVM 裡第一次用到某個轉換的那一刻，整合層級無法確定重現，所以 probe 沒有為它加 chain。

沒有在 halt 之前存檔的窗口，磁碟上的 chunk 是 crash 之前最後一次存下的樣子：原版會在 tick 有餘裕時逐步存下變更過的 chunk（`ServerChunkLoadingManager.unloadChunks`：每個 tick 最多 20 個、同一個 chunk 至少隔 10 秒），所以門的狀態不固定（例如 `trrpending` 的門通常已是一般開門）。playerdata 只在原生 autosave、登出與停服時存；production 另外只在跨越的 Crossed 寫入確認之後存那位玩家（spec v5.7 §10.3，F6-2c fix round 1），寫入沒有確認或被拒時不存。所以沒跨過的參與者（以及 `crossedpending` 那位 Crossed 沒有確認的人）回到上一次存檔的位置，Crossed 已確認的人在 U。

重試與續行的 chain（F6-2d-1，`M5CollapseRetryChains`）：crash phase 都從 DORMANT 的 NEW 收據開始（一人），halt 當下不是 PASSAGE_READY 或終局，而是 DORMANT、SEALED 或 COLLAPSING＋DISABLED。restart 開服時走窗口表（`expectAtRestart`），窗口列宣告 `withRecordKept` 時必比對開服時的 record 與 halt 當下記下的摘要相同（`recordKeptAcrossTheRestart`；F6-2d-1 時只在 halt receipt 有摘要時比對，F6-2d-2 Step 0 起四個窗口都宣告，`w8`、`w8late`、`w9cd` 也比對），並以 probe 的 ticket 同步載入原艙附近（`fixture.loadAroundTheChamberNow`，`chamberLoadedBeforeTheFirstTick`：來源艙已載入是 §7.1／§11.2 觸發成立的條件之一。fixture 的原艙在 spawn chunks 內，開服時本來就已載入，這是保險。原艙還沒載入時的觸發由 H7 的三條 chain 驗：spec v5.9 §7.1 起這次觸發不消耗，F6-2d-1 時會落空、要離開再進入一次，見 M5 implementation note 的 F6-2d-1 與 H7 兩節）。之後由觸發（或開服之後的第一次 RESOLVE）續行，再接 `passage` 的 `resolve`／`ready`／`cross`／`ended`：

- `w8`：參與者在第一個 tick 之前 JOIN 在艙內（`dormantWhenJoined`）；開服之後的第一次觀察就提交（`committedOnTheFirstObservation`，沒有移動）；RESOLVE 之後閘門第一次以位準評估就進 PREPARE（`preparedWithoutAnEdge`）；拿掉 Controller 上方的紅石塊退回 WAITING（`leftPrepareOnPowerLoss`），放回之後 40 tick 都不再進 PREPARE（`gateWaitsForAnEdge`：之後只看邊緣）；離開再進入才到 PASSAGE_READY，終局時「進入 PREPARE」恰兩則（`preparedAgainOnlyAfterTheEdge`）。以真重啟取代同 JVM test 以 `markStartup` 反射模擬的開服。
- `w9`、`w9io`、`w9cd`：參與者 JOIN 在艙外。`w9` 由艙外進入 → 重試一次（`retriedOnceAfterTheRestart`）→ RESOLVE 把 DISABLED 視為 §8.3 已完成（`disabledReenabledOnTheRetry`：改回 EAGER_ENABLED、物化、目的地確定，沒有 AUTHORITY_CORRUPT）→ 終局。`w9io` 在進入之前以 API 造出一筆「另一個 session」的 allocation entry，並讓它的讀回失敗（隨機 intent 呼叫 `lookupOrAppendAllocation`＋`CHECKED_READ_FAULT`：`otherAppendUnconfirmed`、`otherAppendLanded`；journal 沒有對應的 record，之後也沒有重啟，所以不評估那個 session），第一次重試在 RESOLVE 第 1 步封存為 ALLOCATION_IO_FAILED（`firstRetrySealedOnTheAllocation`：仍是 DISABLED、沒有物化），退避 205 tick 之後的第二次重試（`retriedAgainAfterTheBackoff`）仍改回 EAGER_ENABLED（`disabledReenabledAfterTheAllocationRetry`），終局的 allocation ledger 另有那一筆（`End.withOtherAllocations`，`oneAllocationForTheTokenWithTheOthers`）。`w9cd` 開服時就是 COLLAPSING，本 instance 的第一次 RESOLVE 就改回（`firstResolveReenabledTheDisabled`，沒有經過 SEALED）。
- `unreadable`：JOIN 在艙外 → 由艙外進入 → 開服之後第一次重試（`retriedOnceAfterTheRestart`）→ RESOLVE 追加 discovery → 終局；crash phase 已驗證同一個 instance 內退避期過後的邊緣觸發也不重試。
- H7（spec v5.9 §7.1「來源艙還沒載入時，這次觸發不消耗」、§7.3、§11.2、§4 H7）：
  - `w8late`、`unreadablelate`：restart 不預先載入原艙附近，開服時把 spawn chunks 的半徑改為 0（`restartPhase(..., ChamberAtStart.UNLOADED, ...)`，由 `started` 的 case `UNLOADED` 做；DORMANT 與 SEALED 沒有來源 ticket，原艙附近在第一個 tick 就卸載，`chamberUnloaded`），之後參與者 JOIN 在艙內（`chamberNotLoadedAtTheJoin`、`unchangedBeforeTheJoin`；原艙附近在 JOIN 之後約 2 tick 由玩家的 ticket 載入）。不離開再進入，20 tick 內提交（`committedWithoutReentry`）／重試一次（`retriedWithoutReentry`），再接 `passage.steps(null)` 到 (b) 終局。「已載入」直接以 production 的 `CollapseService.neighborhoodLoaded` 判斷（艙體向水平外擴 3 格的 chunk 都是 FULL，只查詢）：F6-2d-2 Step 0 起經 testmod 的 split package accessor `CollapseServiceTestAccess`；H7 時是 testmod 自己的複本，Javadoc 誤寫「testmod 讀不到」（production 若改了外擴範圍，複本會讓拿掉修正的 chain 也 PASS）。
  - `waitinglate`：開服時是 COLLAPSING（目的地都已確認），原艙附近沒有載入，參與者在第一個 tick 之前 JOIN（艙外）並移到艙內（`insideBeforeTheFirstTick`）；RESOLVE 在第一個 tick 重新確認，閘門在下一個 tick 第一次評估。不離開再進入，20 tick 內進 PREPARE（`preparedWithoutReentry`）。來源 ticket 是 attach 加的，chunk 有時在第一次評估之前就已載入（這時驗不到落空，GREEN 仍成立）；receipt 記下 `resolvedAtPhaseTick`、`chamberLoadedAtPhaseTick`、`preparedAtPhaseTick`。確定性的回歸是 JUnit `EntryWatchTest` 的兩個 test：`theFirstGateEvaluationWaitsOnlyForAnUnloadedSourceChamber`（`EntryWatch.gate` 的第一次評估）與 `theWaitingGateEvaluatesOnTheLevelOnceTheSourceChamberLoads`（經 `CollapseService.Track` 的接線：第一次評估遇到 NOT_LOADED、之後載入，`resetGate` 之後重來）。F6-2d-2 Step 0 把 `gateEvaluated` 移進 `EntryWatch` 之後接線才能不經 server 測（H7 時 JUnit 只涵蓋 `level`，這裡寫的「確定性的回歸」說得太滿）；`PrepareGate.edge` 本身只剩呼叫 `track.entry(false).gate(...)` 的一行，那一行要 server，由這條 chain 與 `w8` 涵蓋。
  - COLLAPSING 在執行期間不會因為卸載而落空：attach 與提交都取得來源 ticket，原艙附近一直是載入的（H7 的觀察 `obs-waiting-2` 的 W-i）。
- PREPARE 的原艙門的 chain（F6-2d-2 B1，`M5CollapseDoorChains`，spec v5.10 §7.3「套用量子膜的條件」「門狀態的重新套用」、§12 的 COLLAPSING 列；交接清單 F6-2-08、F6-2-10）：兩條共用 `READY_HELD`（`readyHeldCrash`）。crash 點在既有的 `CollapseReadyHoldMixin`：`readyHeld` 回 true、取消這次提交之前另呼叫 `reachedCrashWindow(READY_HELD, ReadyHeld(view))`；同一個 tick 的 `prepareDoor` 已在 `ready` 之前執行，projection ledger 已 COMPLETE，PREPARE 由暫緩保持（hold 類，不靠時序）。條件：這條 chain 的 session、COLLAPSING、原艙門 25 格都是 sealed 量子膜。halt 之前：磁碟上的 record 是那一筆 COLLAPSING（`collapsingOnDiskWhileReadyHeld`，經 `recordOnDisk` 記下摘要；這一列 `withRecordKept`）、暫緩至少一次（`readyHeldAtHalt`）、參與者在艙內、COMPLETE（`projectionCompleteAtHalt`）；原生存檔之後 playerdata 在來源世界、磁碟上的門是 sealed 量子膜（`sealedDoorOnDiskAtHalt`）。restart 都以 `ChamberAtStart.PRELOADED` 開服，PREPARE 只修復 0 格（`repairedNothing`）：
  - `waitingdoor`（F6-2-08，T-START 的跨 JVM 版本）：開服時門在記憶體裡也是 sealed、沒有人在線上（`sealedDoorAtStart`、`nobodyOnlineAtStart`）→ 重啟之後第一次載入的那個 tick 排入一則 NORMALIZE、原因「重啟之後第一次載入」，那個 tick 門仍是 sealed（`normalizeQueuedOnTheFirstLoad`、`notWrittenWhenObserved`）→ 排入時記下的 tick（N）結束時門是一般開門、「已依 collapse view 重新套用（NORMALIZE：APPLIED，tick N）」一則（`appliedOnTheQueuedTick`）→ 40 tick 每個 tick 一般開門、沒有「進入 PREPARE」、COLLAPSING、排入與套用各一則、沒有人在線上（`plainOpenWhileWaiting`），之後 RESOLVE 完成恰一則（`resolvedWhileWaiting`：閘門的第一次評估時沒有人在艙內，所以這段期間是 WAITING）→ 參與者 JOIN（crash 前存的位置在艙內）、同一個 tick 移到艙外（step `join`）→ `passage.steps`：由艙外進入（邊緣）→ PREPARE → PASSAGE_READY → 跨越 → (b) 終局。
  - `preparedoor`（F6-2-10）：第一個 tick 之前裝上 `READY_HOLD`、參與者 JOIN 在艙內、另一位非參與者（新的 UUID，不在收據裡）JOIN 並移到艙內、與參與者錯開（`bothInsideBeforeTheFirstTick`）→ 閘門以位準評估進 PREPARE（`enteredPrepareOnTheLevel`）；那個 tick 門已是一般開門（`plainOpenWhileTheVisitorIsInside`，F6-2-10 的目標斷言）、「艙內有非參與者玩家，原艙門維持一般開門」一則、NORMALIZE 排入一則而沒有套用的 INFO（`prepareDoor` 先移除這座艙待套用的門）、RESOLVE 完成一則（`preparedOnTheLevelWithTheVisitorInside`）；進入 PREPARE 的 server tick 不晚於 NORMALIZE 排入時記下的 tick N（`preparedBeforeTheQueuedNormalize`，F6-2d-2 B2a：這條 chain 的前提。同一個 tick 裡 `prepareDoor` 在 `applyPending` 之前，PREPARE 晚到 N+1 時 NORMALIZE 已先把門打開，一般開門就證明不了 PREPARE 的判斷）→ 每個 tick 一般開門，直到準備完成、PASSAGE_READY 的提交第一次被暫緩（`readyHeldWithTheVisitorInside`）→ 再 20 tick 每個 tick 一般開門 → 非參與者移到艙外 → 下一個 tick 是 sealed 量子膜、「套用 sealed 量子膜」一則（`resealedOnTheNextTick`）→ 釋放暫緩 → `passage.ready`／`cross`／`ended`。「門的 25 格內有 entity」（含重啟之後 entity storage 還沒載入也當成門口有人）沒有另做變體（理由見 M5 note 的 F6-2d-2 B1 一節，交給 B2 的 `sealdoorway`）。
  - 本來關著的門保留關著（F6-2-08 的另一半）：`w2`、`w3`、`w5` 的窗口列宣告 `withDoorAtStart(CLOSED)`（F6-2d-2 B2a 起；之前是 `M5CollapseDormantChains` 的 `CLOSED_DOOR_AT_RESTART`），restart 在 JOIN 之前多兩個 step（`M5CollapseDoors.closedDoorKeptByTheReapply`）：重啟之後第一次載入的那個 tick 排入一則 NORMALIZE，那時門是關著的（`normalizeQueuedForTheClosedDoor`）→ 排入時記下的 tick 結束時門仍關著、沒有「已依 collapse view 重新套用」的 INFO，而且（F6-2d-2 B2a 起）排入的 INFO 仍恰一則、這座艙沒有待套用的門（`closedDoorKeptByTheReapply`；B1 的版本抓不到「延後到下一個 tick 才把關著的門打開」）；step `join` 在 JOIN 之前再驗門仍關著、沒有套用、排入恰一則（`closedDoorStillKeptAtTheJoin`，JOIN 的 tick 不變）。
- SEALED 的原艙門的 chain（F6-2d-2 B2，`M5CollapseDoorChains`，spec v5.10 §7.3「門狀態的重新套用」「門口有人時的規則」、§11.2、§12 的 SEALED 列；交接清單 F6-2-09、F6-2-11）：crash 都在進入 SEALED 的寫入已確認、`sealCommitted` 排入關門與記 WARN 之前（記憶體與磁碟上的門都還沒有動）。restart 都以 `ChamberAtStart.PRELOADED` 開服；開服時（第一個 tick 之前）門在記憶體裡也是窗口列以 `withDoorAtStart` 宣告的門（`doorInMemoryAtStart`；F6-2e Step 0 起 chain 不再寫死，建立 phase 時以 `requireDoorAtStart(window)` 讀那一列，F6-2e-1 由 `doorAtStart` 改名），並記下門口的 entity storage 是否已載入（取證 `doorwayEntitiesLoadedAtStart`）。重新套用的關門以「排入 → 套用」兩個 step 斷言：`closeQueued`（10 tick 內；排入恰一則 CLOSE_ON_SEALED、原因「重啟之後第一次載入」、那個 tick 門與開服時相同、這座艙待套用的是 CLOSE_ON_SEALED，`closeQueuedOnTheFirstLoad`）→ `closeApplied`（20 tick 內；門改為目標、套用的 INFO 恰一則是 CLOSE_ON_SEALED 而且記的 tick ≥ 排入時記下的 tick、排入仍恰一則、沒有待套用的門，再加上各 chain 的條件）。可重試的原因：終局斷言沒有開服時的提醒（`noSessionError`）。
  - `sealclose`：`closeQueued`（門仍開著）→ 門關上一次（`closedOnceAfterTheRestart`）→ 參與者 JOIN 在艙外、照一般方式開門（SEALED 照一般門，`openedNormallyWhileSealed`）→ 40 tick 門一直開著、排入與套用各一則、沒有待套用的門、record 仍是 SEALED（`closedOnlyOnce`）→ 由艙外進入 → AUTHORITY_UNREADABLE 是 restart-only，開服之後的第一次觸發即重試（`retriedOnceAfterTheRestart`）→ `passage.steps(null)` → (b) 終局。
  - `sealdoorway`：`closeQueued`（門仍關著）→ 門改為一般開門、不關在盔甲座上（`plainOpenForTheDoorway`：另要求門口恰有 probe 放的那一座盔甲座；套用的 tick 與 probe 第一次在門口看到 entity 的 tick 只記為 proof，F6-2e Step 0 拿掉了「套用的 tick 不早於看到它的 tick」這個恆真的子條件）→ 移走門口的盔甲座（恰一座，`standRemovedFromTheDoorway`）→ JOIN 在艙外 → 由艙外進入 → 重試 → (b) 終局。F6-2e-1：門口的斷言只數 probe 自己放的盔甲座（`M5CollapseDoors.doorwayStands`，production 的 `doorwayBox`），移走時也只移走盔甲座；原本 `standRemovedFromTheDoorway` 移走門口的所有 entity、要求恰一個，世界生成的動物存在門口時是「移走 2 個 entity」（F6-2e Step 0 的 run-all-1）。所有 chain 的原艙另在蓋好之後清掉附近的非玩家 entity（`M5CollapseFixture.clearAroundTheOrigin`，見上方類別表）。
  - `sealmembrane`（變體 (i)，T-SMEM 的跨 JVM 版本）：開服時沒有參與者，非參與者（新的 UUID）JOIN 之後移到艙外（`visitorOutsideAtStart`）→ `closeQueued`（門仍是 sealed）；同一個 tick 非參與者以 port 使用門（`M5GameTestSupport.useDoor`，不切換門）：PASS、門仍是 sealed、沒有「取消還沒套用的關門」的 INFO、待套用的仍是 CLOSE_ON_SEALED（`membraneKeptOnTheVisitorUse`）→ 門關上、量子膜清掉、仍沒有取消的 INFO（`closedFromTheMembrane`）→ 參與者 JOIN 在艙內（halt 之前存的位置；開服之後的第一次觀察沒有人在艙內，JOIN 之後出現在艙內就是邊緣，`stillSealedAtTheJoin`）→ PROJECTION_FAILED 是 EDGE_WITH_BACKOFF，開服之後的第一次觸發不受退避限制（`retriedOnTheJoinEdge`）→ RESOLVE → 閘門第一次以位準評估 → PREPARE → (b) 終局。
  - `sealmembranejoined`（變體 (ii)，H9 (a) 的跨 JVM 版本）：參與者在第一個 tick 之前 JOIN 在艙內（`joinedBeforeTheFirstObservation`）→ 第一次觀察（tick N-1）同時排入一則 CLOSE_ON_SEALED（tick N）、由 SEALED(PROJECTION_FAILED) 重試一次（`queuedAndRetriedOnTheFirstObservation`）；同一個 probe step 拿掉 Controller 上方的紅石塊（重試的觸發要求來源艙有電，所以在重試的 tick 之後才斷電）→ tick N「session 已不是 SEALED」恰一則、門改為一般開門、「（NORMALIZE：APPLIED，tick N）」恰一則（`normalizedAfterTheRetry`）；開服到 tick N 每個 tick 門都沒有關上（`doorNeverClosedAfterTheRestart`）→ RESOLVE 完成時沒有電、沒有進 PREPARE（`resolvedWithoutPower`）→ 40 tick 一般開門、COLLAPSING、沒有「進入 PREPARE」、沒有 ERROR、沒有待套用的門、參與者沒有移動（`plainOpenWhileWaitingWithoutPower`；閘門走「來源艙沒有電」這條路徑保持不成立）→ 放回紅石塊，下一個 tick 仍沒有進 PREPARE（閘門已評估過、只看邊緣，`poweredWithoutAnEdge`）→ 參與者離開再進入（§7.1 的邊緣）→ PREPARE → (b) 終局，「進入 PREPARE」恰一則（`preparedOnlyAfterTheEdge`）。
- W10（F6-2e-1，`M5CollapseUnsupportedChain`，spec §11.3、§12 的「MEASURED，Nether／End，NEW／EXISTING」列；交接清單 F6-2-04；同 JVM 的 G-NLIVE、G-NDOR、G-NETHER 以 fixture 與 `markStartup` 模擬的開服由真重啟取代）：
  - crash：關掉生物的自然生成（`doMobSpawning`）、在 Nether 蓋兩座以石牆圍住的原艙（Controller (8,70,8) 與 (24,70,8)，清掉附近的非玩家 entity），NEW 的參與者照 `fixture.arm` 的寫法在第一座以真實的 LOW→HIGH 供電與 Buff 啟動 → SUPERPOSITION → 在 operation guard 內經 ledger 選 NEW 門（G-NLIVE 的寫法：M5 拒絕 Nether 的新選擇，M4 沒有這條規則）→ 同一個 step 寫入另兩筆收據、原生存檔、把 journal 換成 schema 3：以全新的 `SessionRecoveryState`（沒有 M5 證據，production 的 `writtenSchema` 是 3）寫出 envelope，正式檔讀回確認 `SchemaVersion` 3、`m5Evidence` false、record exact。M5 在這個 JVM 從沒有處理過這批收據：下一個 tick 塌縮流程開始處理其中任何一筆之前就 halt。選 halt 而不是正常停服：停服會存 playerdata、在 journal dirty 時重寫成 schema 4，probe 收下的連線也會斷線。
  - restart：開服時（上表）→ END 的 DORMANT 在開服之後的第一次觀察就取消（`dormantCancelledOnTheFirstObservation`：「不支援的來源維度，已安全取消」一則、沒有提交）→ NEW 的參與者 JOIN 在走廊、被攔截（拿掉 Buff，同 G-NLIVE），SOURCE 的參與者 JOIN 在第二座艙外 → M4 的保留式 recovery 返還到 Nether 的第一座艙內，record 仍是 MEASURED（`returnedWithoutCommitting`）→ 走廊清理、DORMANT 之後取消（`cancelledAfterTheRetainedRecovery`：取消的 INFO 一則（候選 New）、沒有提交、從沒有寫出 COLLAPSING、先寫成 DORMANT）、原艙解除封鎖（`originUnblocked`：presence NONE、沒有 runtime 與來源 ticket、Controller 不是 ARMED、power state 不是 RETURNING）、沒有人被困住（`nobodyTrappedAfterTheCancel`）→ 參與者照一般方式開門（`originDoorOpensNormally`）→ SOURCE 的參與者由艙外進入 → COLLAPSING（SOURCE）→ SOURCE fast path → 終局（`sourceReceiptCompleted`、`sourceChamberUnblocked`、`nobodyTrappedAtTheSource`）→ spec §12 的四件事（`catalogUnchanged`、`nothingAllocated`，三個 session 都沒有 WARN／ERROR，`noSessionError`）。每個 tick：catalog 一直是空的、NEW 從沒有寫出 COLLAPSING（`catalogUnchangedEveryTick`、`newReceiptNeverCommitted`）。不以 probe 的 ticket 載入 Nether 的原艙：NEW 的返還靠 attach 為它取得的來源 ticket（`newSourceTicketAtStart`，proof），SOURCE 的觸發靠參與者自己的 ticket。
- crash 點：`DORMANT_STEP`、`SEALED_STEP` 在 `CollapseService.step` 的開頭（testmod 的 `CollapseServiceCrashWindowMixin`），觀察完之後才裝上，所以 halt 一定在觀察之後；`MATERIALIZE_SEALED`（F6-2d-2 B2 起另有 `UNREADABLE_SEALED`、`UNREADABLE_SEALED_DOORWAY`、`PROJECTION_SEALED`，依序排在它之後）在 `commitRollForward` 的回傳點；`CATALOG_DISABLED` 在 `CollapseAuthorities.changeCatalogAvailability` 的回傳點。這幾條 chain 的 restart 不在 JOIN 之前載入投影：窗口表的一列指定 `recognizingBeforeJoin` 時在 `onInitialize` 丟出。

`unload`（M5 H5）不經塌縮流程（原版的機制與 ticket 的類型無關），在 fresh 世界的 overworld，以 testmod 自己的兩種 ticket 操作遠離 spawn 的 chunk（C1＝chunk (-64,64)、C2＝chunk (64,-64)），類別是 `M5CollapseUnloadChain`。殭屍的確定性做法：C 載入、穩定之後，在一個 tick 結束時移除它的 ticket，並讓 server thread 睡 1 秒，之後的 tick 都落後排程（`unloadChunks` 每個 tick 最多移 200 個 holder、不排空卸載佇列）。C 的 holder 出現在 `chunksToUnload` 的那個 tick，以第二種 ticket（半徑 8）再載入，下一個 tick 取回同一個 holder 物件（`sameHolderTakenBack`）。再載入之前裝上 chunk 讀檔的保留（`M5ChunkUnloadHooks.CHUNK_READ_HOLD`：與 C 距離 12～19 的讀檔，結果留到放行才交出；F6-2b 的 `vr-hold`），C 的 refCount 因此大於 0。H5 的兩個 hook 在 `M5ChunkUnloadHooks`（F6-2c Step 0 由 `M5TestHooks` 拆出，沿用 `M5TestHooks.Slot`）。

- `unload-takeback`：等殭屍在 refCount > 0 時執行過（step `staleTaskAwaited`，最多 300 tick；F6-2c Step 0 由 `staleTaskRan` 改名，因為等滿也會完成）→ 放行讀檔 → C1 回到 FULL、refCount 歸零 → 放金塊標記，同一個 tick 移除全部 ticket → holder 不在 `currentChunkHolders`、也不在 `chunksToUnload`，chunk 已卸載（`unloadedAfterTakeBack`）→ 殭屍確實在 refCount > 0 時執行過（`staleTaskSeenWhileHeld`，刻意放在卸載的斷言之後）。修正前後都成立；production mixin 改成無條件 cancel 時失敗在 `unloadedAfterTakeBack`（之後停服也會卡住）。
- `unload-shutdown`：開服時以 raw MCA 讀回 C1 的標記（`takenBackChunkSavedOnDisk`；結果另寫 `marker-on-disk.json`，因為修正前這個 phase 不會寫出 `final.json`）。C2 的讀檔保留到停服開始之後 200 ms，取回之後 2 tick 停服。修正前，停服的 `unloadChunks(() -> true)` 一直重排殭屍、main thread 回不來，由逾時處置判 FAIL（`timeout.json`；jstack 的 server thread 停在 `shutdown → … → unloadChunks` 的卸載佇列排空迴圈，取樣可能落在 `method_60440 → tryUnloadChunk`，也可能落在 `CompletableFuture` 完成之後的 `postFire`：H5 的兩次 `timeout.json` 都是後者）。修正後正常停服，`SERVER_STOPPED` 時斷言 C2 被取回的 holder 的舊工作被丟棄、沒有任何被取回的 holder 的工作照原版重排（`staleUnloadTaskDropped`）。
- receipt 的 witness：`zombie`（holder 的物件 id、各步驟的 tick、refCount、卸載佇列的長度、保留的讀檔數）、`unloadTaskWitness`（`M5ChunkUnloadHooks.UNLOAD_TASK_WITNESS`：被丟棄與照原版重排的工作數，全部與 C 分開記；testmod 的 mixin 把被取回 holder 的重排交給 `M5ChunkUnloadHooks.staleReschedule` 呼叫原本的方法，比對前後 `tryUnloadChunk` 本體的進入次數，一次記下丟棄或照原版重排，被動計數，不在 production 加 test seam）、`shutdownMillis`（`SERVER_STOPPING` 到 `SERVER_STOPPED`）。witness 開服時安裝、停服之後移除；讀檔保留經 `run.install`，請求停服之前移除，已保留的讀檔由它自己的 thread 在停服開始之後放行（請求停服與 crash report 兩條停服路徑都會放行，F6-2c Step 0）。

`h6race`（M5 H6）也不經塌縮流程，類別是 `M5CollapseTemplateRaceChain`，只有一個 stop phase `h6race-starts`。原版的 race 只需要「兩個世界共用 template、同 seed、同時生成同一個 jigsaw 結構的 start」：fresh 世界以 production 的 `UniverseRegistryState.allocateOverworld` 與 `UniverseLifecycleService.materializeAllocated` 物化一個 U（`universeMaterialized`），等兩個世界的 holder 數與狀態連續 40 tick 不變（`idle`），再對九種 jigsaw 結構（village 五種、pillager_outpost、trail_ruins、ancient_city、trial_chambers）依序：

- `find-*`：以 structure set 的 `RandomSpreadStructurePlacement` 與 `getValidStructurePosition` 在 chunk (256,256) 附近找 start（不生成任何 chunk；`startFound`），兩個世界都加上 level 為 `STRUCTURE_STARTS` 的 testmod ticket（只讓 holder 存在；`ChunkTicketManager.addTicketWithLevel` 直接指定 `ChunkLevels.getLevelFromStatus(STRUCTURE_STARTS)`，F6-2d Step 0，不再以負的半徑換算）。
- `load-*`（下一個 tick）：在同一個呼叫裡對兩個世界的 holder `load(STRUCTURE_STARTS)`，接著兩邊各自 `updateChunks()`（`holdersExist`、`notGeneratedBeforeLoad`）。兩個世界的開始時間差在 µs 級，兩邊以同一個順序第一次計算同一批 template 的 JIGSAW key。例外（F6-2d Step 0）：`ancient_city` 有 `start_jigsaw_name`（`city_anchor`），`find-*` 的 `getValidStructurePosition` 在 server thread 上同步執行 `findStartingJigsawPos`，已替它的 start template 預熱快取（`StructurePoolBasedGenerator.java:80-82`）；只有這一個 template 不在兩個世界間 race，它的 children 仍會（其他 8 種沒有 `start_jigsaw_name`）。
- `generated-*`：兩個世界都到 `STRUCTURE_STARTS`（600 tick 內，否則 FAIL），兩邊都有這個結構的 start（`structureStartInBothWorlds`），而且 piece 的類型、bounding box 與 pool element 依序相同（`sameStructureStartInBothWorlds`：同 seed 的 lockstep 是 race 的前提），之後移除 ticket。

全部完成之後正常停服。receipt 的 `h6race` 記下每個結構的 chunk、找 start 的環數、比對的列數（start 一列加上每個 piece 一列）與 tick，另記 `availableProcessors`。

- 修正前（H6 Step 0 的最小重現、H6 的 RED）：在第一個結構（village_plains，chunk (207,322)）丟出 `ConcurrentModificationException`（「Exception generating new chunk」，`HashMap.computeIfAbsent` ← `StructureTemplate$PalettedBlockInfoList.getAllOf`），之後停服卡住，由逾時處置判 FAIL（`timeout.json`）。CME 之後停服卡住是原版的行為（同步生成步驟丟出例外時，`ChunkLoader` 持有的 holder 不會釋放），不在 H6 處理。修正後約 100 tick 完成、正常停服。
- 原版的 worldgen worker pool 是邏輯核心數減 1、最少 1（`Util.java:201`）。**只有一條 worker 的機器看不出 RED**：兩個世界的 mailbox 不會同時執行，`h6race` 在那種機器上 PASS 不能當成修正有效的證據（看 receipt 的 `availableProcessors`）。確定性的回歸是 JUnit 的 `StructureTemplateCacheConcurrencyTest`（兩個 CI job 的 `build` 都會跑；三個情境各 200 輪，修正前每個情境都有 85% 以上的輪次 CME；它在 stdout 輸出 `availableProcessors` 與快取的實際型別，核心數很少時同樣不一定看得出 RED）。

### 新增 phase

1. 需要新的 crash 窗口時：在 `M5TestHooks.CrashWindow` 選既有的值或新增，在窗口成立的程式點加 hook mixin（呼叫 `M5TestHooks.reachedCrashWindow(window, detail)`，`remap=false`、`require=1`），登記在 `quantumchamber-test.mixins.json`。窗口表以 `CrashWindow` 為 key、一個值一列，所以同一個程式點上條件不同的窗口各要一個值，mixin 在同一個注入點依序以這幾個值呼叫（F6-2c：`commitRollForward` 的回傳點有 `CROSSED_COMMITTED`、`CROSSED_UNCONFIRMED`、`RECOVERY_SEALED`、`RECOVERY_REJECTED` 四個；F6-2d-1 另加 `MATERIALIZE_SEALED`）。F6-2d-1：`commitRestore` 的回傳點也改成一個注入點、依序以 `COLLAPSING_COMMITTED`、`READY_COMMITTED` 呼叫（與 `commitRollForward` 相同的寫法，共用一個 detail）；新的 `CollapseServiceCrashWindowMixin` 在 `CollapseService.step` 的開頭依序以 `DORMANT_STEP`、`SEALED_STEP` 呼叫（detail 是那一筆 flushed 的 record，每個 tick、每個 session）；`CollapseAuthoritiesCrashWindowMixin` 在 `changeCatalogAvailability` 的回傳點以 `CATALOG_DISABLED` 呼叫。
2. 在窗口表（`M5CollapseWindows.table()`）加一列 `row(rows, window, condition, beforeHalt, atRestart, prepared)`（`WINDOW`：crash 點成立的那一刻就取證、halt）。要讓 production 先處理完那一刻的結果再 crash 時，用 `tickEndRow(rows, window, condition, beforeHalt, atRestart, prepared)`（F6-2d-1 起是專用的 factory，取代多一個 `HaltAt.TICK_END` 參數的 `row`，halt 的時點由 factory 決定）：crash 點成立時只記下，在那個 tick 結束時（production 的 `END_SERVER_TICK` 之後）才取證、halt，halt receipt 記 `haltTiming`（F6-2d Step 0 由 `haltAt` 改名，避免與取證的 `atHalt` 混淆；ps1 不讀這個鍵）與 `windowServerTick`，halt 的 tick 與窗口成立的 tick 不同時 refused（F6-2c fix round 1：`CROSSED_COMMITTED`、`CROSSED_UNCONFIRMED`；預設 `WINDOW` 是那一刻）。COLLAPSING 中、RESOLVE／PREPARE 期間的窗口（W1～W6x），restart 的窗口預期都寫在這一列，restart 照 `passage.steps(prepared)` 推進到 (b) 終局，不必改 restart 的程式。其他窗口（F6-2c：PASSAGE_READY 期間、終局之後；F6-2d-1：DORMANT、SEALED、COLLAPSING＋DISABLED）也加一列，以 `AtRestart` 的 `withStateAtHalt`／`terminatedAtHalt`、`withCrossedAtHalt`、`withCatalogDisabledAtHalt` 表達開服時的 record 與 catalog，但 restart 的 step 與終局（`End` 的逐人位置）由 chain 自己組（例如 `M5CollapsePassageChains.restart`、`M5CollapseRetryChains`）：
   - `condition(fixture, detail)`：hook 交來的 detail 是不是那一刻；`beforeHalt(run, fixture, detail, evidence)`：halt 之前的取證（寫進 `halt.json` 的 `atHalt`；丟出時不 halt，phase 照常停止並 FAIL）。
   - `atWindow(run, fixture, evidence)`（F6-2d Step 0，只有 `TICK_END` 的列：`tickEndRow(rows, window, atWindow, condition, …)`；F6-2d-1 起 `WINDOW` 的 `row` 沒有這個參數，誤用不能編譯，加入窗口表時另做防守的檢查）：窗口成立的那一刻在 hook 裡取證（production 在那一刻之後的程式執行之前），寫進 `halt.json` 的 `atWindow`，`beforeHalt` 以 `run.atWindow()` 讀它，比對那一刻與 halt 時的差異（W7 的選門者 playerdata）。參數與 `beforeHalt` 不同，互換位置不能編譯；runner 的 `armCrash` 也以不同的型別收這兩份（`WindowEvidence`、`HaltEvidence`，F6-2d-1）。
   - `AtRestart`（F6-2c 起是具名的 factory 與 wither，沒有指定的欄位是預設值）：`AtRestart.resolved(Resolved.NOTHING／ALLOCATION／CATALOG／MATERIALIZED／DISCOVERY)`（RESOLVE 在 halt 之前完成到哪一步，由它推出 halt 當下是否已物化，以及 allocation、catalog、discovery 的預期；`MATERIALIZED` 是已物化、discovery 還沒有追加，F6-2d-1），再接需要的 wither：`notReturned()`（參與者在 crash 前還沒有返還，W1：另斷言走廊 space 已重建、沒有保留式 recovery 的請求）、`withProjection(PENDING／COMPLETE)`（預設沒有 entry）、`withDisk(check)`（窗口自己的磁碟檢查）、`recognizingBeforeJoin()`（JOIN 之前先載入並辨識投影 Controller）、`withStateAtHalt(PASSAGE_READY／SEALED／MEASURED)`（預設 COLLAPSING：`restartedCollapsing`；其他狀態是 `restartedPassageReady`／`restartedSealed`／`restartedDormant`，MEASURED 是 DORMANT 的收據，F6-2d-1）或 `terminatedAtHalt()`（終局已落盤：`terminatedOnDisk`）、`withCrossedAtHalt(who)`（磁碟上的 Crossed，預設沒有人；狀態是 PASSAGE_READY 或 SEALED 時斷言 `crossedAtRestart`）、`withCatalogDisabledAtHalt()`（halt 當下 catalog 的這筆已是 DISABLED，§8.3 已完成；開服時斷言 `catalogDisabledOnce`、`bootstrapSkippedTheDisabled`，F6-2d-1；F6-2d-2 Step 0 起另斷言 `serverStartedWithTheDisabled`）、`withRecordKept()`（halt 之前的取證要記下這個 session 的 record 的摘要 `recordAtHalt`，restart 開服時必比對 `recordKeptAcrossTheRestart`，沒有摘要或沒有 record 都判 FAIL；終局已落盤的列不得指定，F6-2d-2 Step 0。反向守門（F6-2d-2）：halt 之前的取證記下了 `recordAtHalt`、這一列宣告的 `stateAtHalt` 不是終局（不是 `terminatedAtHalt`），這一列卻沒有宣告 `withRecordKept` 時，`M5CollapseWindows.arm` 交給 runner 的 halt 時的 `HaltEvidence` lambda 裡（這一列的取證之後）丟出 `recordKeptDeclared：…`，不 halt，crash phase 判 FAIL；F6-2d-2 B1 起取證只經 `putRecordAtHalt` 寫摘要，守門與 restart 的比對讀同一個常數 `RECORD_AT_HALT`）、`withDoorAtStart(CLOSED／PLAIN_OPEN／SEALED_MEMBRANE)`（F6-2d-2 B2a：開服時原艙門的預期，預設 `UNSPECIFIED`，不接受指定 `UNSPECIFIED`；開服時以磁碟（raw MCA）斷言 `doorAsExpectedAtStart`，不讀記憶體：`waitinglate` 也用 W5 的列，開服時原艙附近沒有載入，讀方塊會同步載入 chunk）。例如 W7 是 `AtRestart.resolved(DISCOVERY).withProjection(COMPLETE).withStateAtHalt(PASSAGE_READY).withCrossedAtHalt(M5CollapseFixture.SELECTOR).withDisk(…)`，W9 是 `AtRestart.resolved(CATALOG).withCatalogDisabledAtHalt().withStateAtHalt(SEALED).withDisk(…)`。`M5CollapseWindows.expectAtRestart` 依這一列斷言。驗證（F6-2d Step 0 起；F6-2d-1 改寫）：restart 會忽略、或要到開服之後才發現的組合在建表時丟出。只看一個 wither 的規則留在 wither：`withStateAtHalt` 只接受 PASSAGE_READY、SEALED、MEASURED，`withStateAtHalt`／`terminatedAtHalt` 只能指定一次。跨欄位的規則由 `AtRestart.validate(id, prepared)` 在加入窗口表時（`put`）對一列的最終組合驗證一次，訊息帶窗口 id（「窗口表的 <id>：AtRestart 的 …」），wither 的呼叫順序不限：`withCrossedAtHalt` 只用在狀態是 PASSAGE_READY 或 SEALED 的列；`notReturned` 只用在 COLLAPSING（W1）；`recognizingBeforeJoin` 要有 `withProjection`；`recognizingBeforeJoin` 與同一列非 null 的 `Prepared` 只用在 COLLAPSING 的列（通道與終局的 restart 不讀它們）；`withCatalogDisabledAtHalt` 只用在 `resolved(CATALOG)` 的列；MEASURED 的列是 `resolved(NOTHING)`、沒有 projection entry；有預設值的欄位另檢查不是 null（預設值依 static 欄位的宣告順序）。`AtRestart` 的複本以 `clone` 建立，加欄位只改宣告與預設值。entrypoint 在開服之前建好窗口表（`M5CollapseWindows.windows()`），不合法的列讓每個 phase 的 JVM 在開服之前失敗（沒有 receipt，ps1 判 FAIL）。
   - `Prepared(name, mode, cells, afterReady)`：PREPARE 怎麼完成（「準備完成」INFO 的模式與格數，`ANY_CELLS` 為不是 0 格即可）與 READY 時的磁碟檢查；不檢查時為 null。
3. 在 `M5CollapseRecoveryProbe.phases()` 加 entry：phase 名稱 → `PhaseFactory`（在 `onInitialize` 呼叫），通常是 `run -> new <chain 類別>(run).crash(window)` 或 `.restart(window, crashPhase)`。新的 chain family 自己持有自己的狀態，建構時 `new M5CollapseFixture(run)`、`new M5CollapsePassage(run, fixture)`（一個 phase 只能登記一個 `Context`，再登記時開服前就失敗），回傳 `Phase.stop(steps)` 或 `Phase.halt(steps)`，再以具名的方法加上需要的動作：`.beforeStart(…)`（開服前）、`.started(…)`（開服時）、`.everyTick(…)`、`.afterStop(…)`（停服之後）；沒有指定的不做事，每個只能指定一次（F6-2c Step 0：取代位置參數的建構子）。每個 `Step(name, maxTicks, run)` 回 true 才進下一個 step，`maxTicks` 個 tick 內沒完成就 FAIL；整個 phase 另以 3600 tick 為界。同一個 phase 的 step 名稱不得重複（receipt 的 witness 以名稱為鍵；F6-2d-2 Step 0 起 `Phase` 建立時丟出，開服之前就失敗）。要計 tick 的 step 用 `M5CollapsePassage` 的 factory（step 自己的計數器），不要在 chain 共用可變的計數器（同一個 phase 再加一段時會忘了歸零）。選哪一個（F6-2e-1，F6-2e Step 0 quality Minor 3）：等某件事、到時沒有發生要以具名斷言判 FAIL → `awaiting`（每個 tick 的斷言放 `eachTick`）；觸發之後的提交或重試 → `M5CollapseRestartChains.untilTriggered`（`committedWithoutReentry`、`retried`）；固定觀察 N 個 tick → `watch`；都不合用時才用 `counting`（在它裡面手寫「條件成立之前回 false」的等待，到時沒有發生是 stepBounded，不是具名斷言）。
   - chain 的取證經 runner 的 `recordProof(key, value)`（同鍵覆蓋）、`recordFirstProof(key, value)`（保留 `putIfAbsent` 的 null 語意）、`recordProofEntry(key, entry, value)`（累積巢狀 entry，回傳原值是否為 null）；只需讀字串時用 `proofText(key)`，不取得可變 map／list。清理路徑的失敗用 `recordFailure` 追加。runner 的共用身分 metadata、STOP／HALT 組裝等 37 個頂層保留鍵禁止 chain 寫入（含 `status`、`failures`、`observed`、`witness`、`atWindow`／`atHalt`）：寫入前以 `reservedProofKey` 拒絕，記下 failure、事件與 log 並丟出例外，不能靜默覆寫或在收下例外後判 PASS／乾淨 HALT。正常 receipt 的 namespace、鍵與具名斷言不變。
   - `h6race` 的 `idle` 與 `unload` 的 `loadedAgain` 各為 1200 ticks；正常 20 TPS 約 60 秒，讓 runner 有機會先留下 `stepBounded`、目標 step 與 chain 診斷。這是 tick 上限，與 `PHASE_TICK_LIMIT=3600`、harness 的 `IdleSeconds=90`／`PhaseMinutes=8` 分別計算；低 TPS 時不保證早於 wall-clock 逾時。受控未完成情境即使定向 oracle 通過，phase 的 FAIL／非零仍保留，不能當成正常 probe PASS。
   - crash phase：以 `M5CollapseWindows.arm(run, fixture, window)` 裝上 crash 點，最後一個 step 不會完成（等 halt）。由收據續行的 chain（繼承 `M5CollapseRestartChains`）可以直接用基底的 `crash(setup, beforeReceipt, install, window, haltTicks)`；收據不是 DORMANT 的 NEW 時另給一份 `CrashSetup(origin, receipt)`（F6-2e Step 0；收據寫入之前要另做事時用 `withBeforeWrite`，F6-2e-1）。這份骨架的前提是「收據 → 參與者由艙外進入 → COLLAPSING → 窗口 halt」（收據之後的 `enter`、`committed` 寫死）；W10 不套用（M4 時期的 Nether／End 收據由 §11.3 從 MEASURED 取消、不經 COLLAPSING，見下方 `w10`），W11 也不套用（沒有收據，crash 在 M5 authority 初始化）。F6-2e Step 0 的這一條原本把 W10 寫成它的用例，是錯的（F6-2e-1 更正）。crash 點的健康檢查（`crashPointHealthy`）由 runner 每個 tick 在 `everyTick` 之前自動做（F6-2c），`everyTick` 只放 chain 自己的不變量。
   - restart phase：以 `fixture.readCrashReceipt(crashPhase, window)` 讀回 crash phase 的收據（前一個 phase 是正常停止的 setup 時 `window` 傳 null，改讀 `final.json`；不經收據的 chain 用 `run.readStoppedReceipt(phase, 名稱)`：`<名稱>ReceiptPresent`、`<名稱>ReceiptMatches`、`differentStartupNonce`），開服時 `M5CollapseWindows.expectAtRestart`，之後接 `passage.steps(prepared)`，或只取需要的段（F6-2c）：`passage.resolve()`（RESOLVE 完成、進入艙內）、`passage.ready(prepared, who)`（PASSAGE_READY；之後 `who` 站到門板中線內側）、`passage.cross(who)`（`who` 越過中線、傳送到 U；可以只是參與者的子集，`crossedRecorded` 要求 Crossed 恰為 `who`。一個 phase 只取一次：step 名稱固定是 `doorway`／`crossed`，再取一次會在 `onInitialize` 因重名丟出；F6-2d-2 起拿掉原本說的「分幾次」與累計的 `crossedSoFar`）、`passage.ended(() -> End…)`（(b) 全員都已跨過的終局，再以交來的 `End` 斷言；F6-2d-1 由 `steps` 拆出），每個 tick `passage.invariants(...)`；終局以 `passage.expectEnd(End)` 斷言。`End` 以具名的 factory 建立（`End.crossed(fixture)`：全員在 U；`End.inTheSourceWorld(fixture)`：全員在來源世界；`End.degraded(fixture)`：開服時 projection ledger 遺失），再以 `.placed(who, Place.UNIVERSE／SOURCE)` 逐人改位置（F6-2d Step 0 起 `End` 記下建立它的 fixture，不再傳一次）、`.withOtherAllocations(list)`（allocation ledger 在這條 chain 的那一筆之後另有的 entry，`w9io`；F6-2d-1）；要在 step 執行時建立（參與者在開服時才由收據讀回）。
   - 斷言用 `run.expect(名稱, 條件, 細節)`：失敗訊息以名稱開頭，RED 依名稱判定是否失敗在目標斷言。條件本身會讀磁碟（可能丟出）時用 lambda 版本 `run.expect(名稱, () -> ..., 細節)`，讀取失敗也算這個斷言失敗。
4. 多名參與者（W7 起）：`fixture.buildOrigin(n)` 建立並連線 n 位參與者（移到艙外）。收據（`dormantNewReceipt`、`existingReceiptForTheUniverse`）以清單順序建立 cohort，restart 由收據讀回清單（`receiptIdentity` 比對清單順序）；選門者不依清單順序，由收據的 selection（`CandidateSelection.Selected.selectedBy`）推導（`fixture.selectorId()`、`fixture.selector()`；選門之前還沒有收據，W1 由 chain 自己決定誰去選門）。參與者的子集以 `M5CollapseFixture.Who` 表示（`EVERYONE`、`NOBODY`、`SELECTOR`、`OTHERS`，在 step 執行時才決定）：`passage.ready`／`passage.cross`、`fixture.arm(who)`（W1 與 W7 的 LOW→HIGH 供電與 Buff）、`fixture.joinInTheUniverse(who)`（JOIN 在 U，`joinedInTheUniverse`）與 `fixture.joinInTheSourceWorld(who, Inside.INSIDE／OUTSIDE)`（JOIN 在來源世界的艙內或艙外；全員是 `fixture.joinAllInTheSourceWorld(Inside…)`。F6-2d Step 0 由 `joinAll(inUniverse, boolean)`、`join(who, inUniverse, boolean)` 拆開，換位置不能編譯；F6-2d-1 由 `joinInTheSource`／`joinAll` 改名，與 `End.inTheSourceWorld`、斷言 `joinedInTheSourceWorld` 一致；同一個 step 裡先後呼叫就是同一個 tick JOIN）、`fixture.moveInside(who)`（F6-2c fix round 1）、`AtRestart.withCrossedAtHalt`、`End.placed` 都接受它。要從子集取一位時用 `fixture.first(who)`／`fixture.inListOrder(who)`（依清單順序；`Who` 的 Set 的迭代順序未定義）。要讓選門者不是清單的第一位時，以 `fixture.dormantNewReceiptSelectedByTheSecond()` 建立收據（`w7`）。門口的 local x 依清單順序錯開（3.5、1.5、5.5，最多三人；第一位與拆段之前相同）。`moveInside`／`moveOutside`、`players()`、每個 tick 的位置斷言仍對清單裡的每一位。`w7` 與 `trr` 用兩人，其餘的 chain 都只用一人。
5. 在 probe 內安裝 fault：`run.install(slot, value)` 把既有的故障注入裝進 `M5TestHooks` 的 Slot（例如 `run.install(M5TestHooks.JOURNAL_PUT_FAULT, new M5TestHooks.JournalPutFault(run.server(), sid, SessionState.COLLAPSING, 1))`、`MATERIALIZE_FAULT`、`CHECKED_READ_FAULT`、`PROJECTION_WRITE_FAULT`、`NATIVE_MOVE_FAULT`、`FLUSH_PROBE`（`M5GameTestSupport.FlushFault`）；建構子與 `M5GameTestSupport.install*` 相同，只是沒有 `TestContext`）。crash 點也經它安裝；probe 請求停服之前依安裝的相反順序全部移除（halt 時 JVM 直接結束），停服一開始也再移除一次（F6-2c Step 0）。所以停服期間要保留的 hook 不得經 `run.install`，要由 chain 自己以 `Slot.install` 安裝、在 `SERVER_STOPPED` 之後移除（例如 `unload` 的卸載工作 witness，F6-2c 補上說明）。注意 mixin 的順序（F6-2a 實驗，`f6/f62a/`）：`ProjectionWriteFaultMixin` 與 `ProjectionWriterCrashWindowMixin` 都掛在 `ProjectionWriter.write` 的 RETURN，前者在 `quantumchamber-test.mixins.json` 排在前面；fault 把結果換掉（`setReturnValue`，即取消）的那一次，`PROJECTION_REPAIRED` 的 crash 窗口 hook **不會被呼叫**（實測：沒有 fault 時呼叫 1 次，fault 生效的那一次 0 次，fault 用完之後又是 1 次）。所以「投影寫入失敗之後」的窗口不能用 `PROJECTION_REPAIRED` 觀察，要選之後的程式點（例如 SEALED 的提交）。`MaterializeFaultMixin` 掛在 `Minecraft121DynamicDimensionBackend.materialize` 的 HEAD，那個方法上沒有 crash 窗口的 hook，不受影響。
6. 在 `m5-collapse-probe.ps1` 的 `$chains` 加同名的 phase、預期的結束（`stop`／`halt`）與 halt 的窗口（chain 名稱就是 `-Only` 的值），並更新 `run-all.ps1` 的 `$expectedCollapse`。receipt 的 `phaseTable` 與 `$chains` 不一致時腳本判 FAIL；run-all 也逐份以 Count 與區分大小寫的逐元素比較交叉核對，不以逗號串接代替序列，不只核對 receipt 的 SHA。
7. 以 `-Only <新 chain>` 跑 GREEN，並以暫時的 mutation（production，或 probe 自己的比較對象）證明 restart 會失敗在目標斷言（RED）。每次執行都建立新的 runId 與 root，失敗的 root 與 evidence 都保留。

## Evidence 位置

- `-EvidenceRoot`：預設 `<repo>/.superpowers/verification/`（gitignored）。只接受 repo 內、路徑無 reparse point、且被 gitignore 的目錄，否則在建立任何東西之前就拒絕。
- `run-all.ps1` 每次建立新的 `run-all-<GUID>/`，內含 `console.log`、`gate-<label>-<GUID>/`、`recovery-run-<runId>.json`、`collapse-run-<runId>.json`、`ci-<label>-<GUID>/` 與 `summary.json`。個別腳本直接在 `-EvidenceRoot` 下建立自己的 root。
- 由 testmod 固定、不受 `-EvidenceRoot` 影響的位置（`ProbeEvidenceOwner`、`M4CandidateRecoveryProbe` 只接受這個路徑）：M3 receipt 在 `.superpowers/sdd/2026-09-21-m4-candidate-doors/task-9-final-<nonce>/`、`transfer-final-<nonce>/`，M4 recovery receipt 在同目錄 `recovery-<nonce>/`；M5 collapse probe（`M5CollapseRecoveryProbe`）的 receipt 在 `.superpowers/sdd/2026-10-01-m5-collapse-passage/collapse-<nonce>/`。M5 T0（2026-10-01，`2c24d51`）已在沒有 `run/` 與 M3/M4 固定 evidence 目錄的 clean clone 實跑，確認當時的 M3/M4 目錄會自動建立。M5 collapse probe 是後來新增，這個 T0 結果不涵蓋它。M3 gate root 另存每個 phase 的 receipt 複本。
- `run/` 內：GameTest 與 main-only 把 `run/gametest/world`、`run/gametest-legacy/world`、`run/gametest-m5/world`、`run/server` 移到 `<原路徑>.task9-backup-<GUID>-<tag>`，跑完後把 fresh 結果移進 gate root 的 `*-fresh/`，再把原檔移回並逐檔比對 hash（結果在 `<tag>-restore.json`）。M3 與 M4 recovery 每次新建 `run/m3-universe-m4-task9-<GUID>`、`run/m3-transfer-m4-task9-<GUID>`、`run/m4-recovery-<GUID>-<scenario>`，跑完保留。
- 失敗時保留全部 root 與 receipt，修正後以新的 root 重跑，不在失敗 root 上改判。若 restore 失敗，原檔仍在 `.task9-backup-*`，先查明原因再手動移回，不要刪除。

## 當次完整日誌與失敗取證

`gates.ps1` 在每次 Invoke-Gradle 開始前保存 `logs-before.json`；結束時將原日誌保存在該 execution 的 `runtime-logs/`，另產生 `runtime-log.json` 與 `runtime-full.log`。manifest 帶啟停 UTC、launcher／觀察到的 JVM 身分、原 root、每個 piece 的原始／展開 SHA、順序與選入／排除理由。先排除未變檔與前次內容（包括開服時把前次 latest 輪替成新 archive），再按 archive 日期與數字序號、最後 latest 串接當次內容；不依時間戳逐行過濾，stack trace 的無時間行也會保留，原 latest 不改寫。

```powershell
. ./scripts/verification/gate-evidence.ps1
$complete = Read-GateRuntimeLog -Evidence '<本次 gate>/execution'
```

reader 會重核 pieces、順序與完整輸出 SHA；run-all 的 per-test consumer 與 summary 也實際使用此入口。比較 WARN／ERROR 時以這份完整內容為來源，不能只讀殘缺 latest。Main gate 會還原原 `run/server`，所以持久入口是 gate 的 execution 保存副本，完成後不能以已還原的 `run/server/logs` 冒充當次。

F6-3e 起當次 manifest 為 schema 2：成功的 Minecraft invocation 至少要有一份非空當次 piece。沒有檔案、只有舊內容、當次內容為空，分別記為 `missing-log-files`、`no-current-pieces`、`empty-current-pieces`，並拒絕取證成功。純 Windows JUnit／明確的編譯 invocation，以及已失敗的 invocation，明列不適用；不適用模式不能包含任何 `run` task。reader 保留 schema 1 的歷史讀回能力。取證診斷錯誤寫入 `capture-errors.json`，原 exception 或非零 exit 優先，不由診斷錯誤取代。

Invoke-Gradle 遇到 timeout／exception／非零 exit 時仍先 flush stdout／stderr，保存 `execution.json`、當次日誌與 `failure-artifacts.json`／`failure-xml/`。XML 依開始前 SHA／mtime 及能否完整解析分類為 `current-complete`、`stale`、`incomplete`；當次完整只代表取證完整，不代表失敗 run 通過。診斷或複製錯誤另記 `capture-errors.json`，不取代原 exception。停止、owner、鎖與世界還原契約不變。

M5 collapse probe 維持本機 run-all，不加入 CI（既有 X2(a) 裁示）。它依賴 Windows `Win32_Process` 的 commandline／CreationDate 與 Java 21 `jstack`，69 個 phase 各啟一個 JVM，含 31 個預期 HALT；不能把單一測試的時間當成整條 chain 預算。`w12` 最後檢查到 tick620，在正常 20 TPS 約 31 秒，另加開服、worldgen、存檔與停服時間；每 phase 的 `PhaseMinutes=8`、`IdleSeconds=90` 分別限制總 wall-clock 與無進展時間，任一失敗就停止 chain。整輪正常實測時間以 note 的採計 run-all 為準；F7 再整理正式限制。歷史 `h5/sample-jstack.ps1`／`red.ps1` 保留為歷史取證，不追蹤化或修改。

### 完整回歸跨本機午夜：改讀當次日誌（M9 Step0b）

log4j 在本機午夜把 `latest.log` 輪替成 `<日期>-<序號>.log.gz`（開服時也會把前次的 latest 輪替出去）。原本有三處判定只讀單一 `latest.log`，phase 跨過午夜時，午夜前的內容落在輪替檔，會誤判失敗（實例：M7 `run-all-e544446c…` 的 HomeDoor 段 `M7_RUNTIME_MODS`）。依使用者 2026-12-10 第 16 題「改三支，取消午夜限制（建議）」與第 20 題（原文見 M9 note 的範圍裁示），`8a1929e` 改了 5 個驗證腳本，都沿用 `gate-evidence.ps1` 的 `Get-GateLogSnapshot`、`Save-GateRuntimeLog`、`Read-GateRuntimeLog`（與「M7 home probe」節的跨午夜說明同法：執行前快照 logs，排除未變檔與前次內容，再依 archive 日期、序號、最後 latest 串接）。判定條件、既有錯因字串與時限都沒有改；遊戲程式與 testmod 沒有改。盤點見 M9 SDD `step0b/inventory.md`（A 類＝會誤判失敗，B 類＝檢查變弱）。

- M7 GameTest 段（`m7-ci-gametest.ps1`，盤點 A1、B1）：
  - launched：啟動前快照 `<runtime>/logs`（段的 runtime root `run/gametest-m7-<nonce>` 是全新目錄，實際為空）。收尾的 `Save-M7Inputs` 照舊把整個 logs 複製到 `raw/runtime/logs/`，另把其中的 `latest.log` 與 `<日期>-<序號>.log.gz`（不含 debug log）複製到 `raw/runtime/current/runtime-logs/`，由 `Save-GateRuntimeLog` 寫出 `raw/runtime/current/runtime-log.json`（manifest，schema 2；identity 帶 start／end、`runtimeLogMode=minecraft`、`status`（本段的 Gradle／gate 呼叫沒有失敗是 `EXIT_ZERO`，否則 `FAIL`）、`segment`、`nonce`）與 `raw/runtime/current/runtime-full.log`（本段的當次內容串接）。三者都在 `raw/runtime/` 底下，照舊記進 `inputs.json`（kind `runtime`）並綁 SHA-256。
  - 建立失敗時（例如輪替檔不是合法 gzip）不丟出、不蓋掉 Gradle 的原失敗，只把錯因（`M7_RUNTIME_LOG_SAVE：<原因>`）記在 `inputs.json` 的新欄位 `runtimeLogError`（成功時是 `null`；`inputs.json` 的 schema 仍是 1）；`Verify-M7` 看到它有值就以原錯因失敗。
  - `Verify-M7`（launched 收尾、`-VerifyOnly`、run-all 的 `M7_FINAL_PROOF`／`M7_SEGMENT_FINAL_PROOF`、CI 的最後重驗都走這裡）：GameTest 段核完 XML 之後，`inputs.json` 必須恰有 `raw/runtime/current/runtime-log.json` 與 `raw/runtime/current/runtime-full.log` 各一筆記錄，缺了是 `M7_RUNTIME_LOG_MISSING：<檔名>`。接著以 `Read-GateRuntimeLog` 重驗 piece 與串接結果（讀不到是 `M7_RUNTIME_LOG_READ：…`），另要求 schema 2、`minecraft`、`EXIT_ZERO`、`nonempty-current-pieces`、nonce 與段名相符（`M7_RUNTIME_LOG_IDENTITY`），而且 manifest 的 piece 恰等於 `raw/runtime/logs/` 的 `latest.log` 與日期輪替檔（同名同 SHA，`M7_RUNTIME_LOG_PIECES`）。之後 `Assert-M6Runtime`（節流結束列、M4／M5 observer）與 mod 清單（`M7_RUNTIME_MODS`）都讀 `runtime-full.log`，不再只讀 `raw/runtime/logs/latest.log`；條件不變。`raw/runtime/logs/latest.log` 照舊要求恰一筆、本次寫出（`M7_NOT_CURRENT`），只是不再拿來做判定。`Scale` 段沒有 runtime log，不受影響。
  - 舊 root：`8a1929e` 之前產生的 root 沒有 `raw/runtime/current/`，新版 `-VerifyOnly` 以 `M7_RUNTIME_LOG_MISSING：runtime-log.json` 拒絕。刻意不退回只讀 `latest.log`：那等於放寬檢查（跨午夜時又只看得到午夜之後），而 run-all 的 summary 與 CI 的最後重驗都只讀同一次執行產生的新 root，不需要退路。要重驗舊 root，用產生它的那一版腳本。
  - SelfTest（`-VerifyOnly -SelfTest`）：每個 GameTest 段多 7 例，由 34 例變成 41 例（`Scale` 不變）。`runtime-log-missing` 拿掉 `inputs.json` 裡 `runtime-log.json` 的記錄，預期 `M7_RUNTIME_LOG_MISSING：runtime-log.json`。另 6 例是合成 log（寫在本次的 `selftest-<GUID>/runtime-log/`，保留；與正式路徑共用 `Save-M7RuntimeLog`、`Test-M7RuntimeLog`）：
    - 跨日正例 `runtime-log-cross-day`：mod 清單在午夜前的輪替檔、節流結束列在新的 `latest.log`，必須 PASS，而且選到的是 `<日期>-2.log.gz`＋`latest.log`，開服時輪替出的前次內容標 `pre-run-content-rotated`；
    - 前提 `runtime-log-latest-only`：同一份只讀 `latest.log` 必須 `M7_RUNTIME_MODS`，正例才證明讀到了輪替檔；
    - 負控 `runtime-log-pre-phase-archive`（前次內容不得採用）、`runtime-log-unchanged-archive`（啟動前已存在、未變的 archive 不得採用）、`runtime-log-mods-missing`（真的缺 mod 清單）都是 `M7_RUNTIME_MODS`；`runtime-log-corrupt-archive`（輪替檔不是 gzip）是 `M7_RUNTIME_LOG_SAVE`。
- M4 recovery 的 `readback-fault` phase（`m4-recovery-probe.ps1`，盤點 A2）：
  - 只有這個 phase 在啟動前快照 `<root>/logs`（root 由 `New-OwnedRoot` 新建，這是它的第一個 phase，實際為空）；其他 24 個 phase 不讀 log 內容，行為不變。
  - 收尾的 `Read-M4PhaseRuntimeLog` 把 `latest.log` 與 `<日期>-<序號>.log.gz` 複製到 phase 證據的 `runtime-logs/`，寫出同目錄的 `runtime-log.json`（identity 帶 start／end、`minecraft`、`status`、`phase=readback-fault`、Gradle 與 JVM 的退出碼）與 `runtime-full.log`；建立或讀回失敗是 `M4_PENDING_RUNTIME_LOG：<原因>`。exact stack、`JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED` 恰一次、ERROR 恰兩則、停服崩潰不得出現等判定（抽成 `Assert-M4PendingLog`，錯因字串不變）改讀 `runtime-full.log`，不再讀單一 `latest.log`。`latest.log` 複本照舊保留為附帶證據；receipt（`pending-oracle.json`）的原件清單多 `runtime-log.json`、`runtime-full.log`，連同 `pending-journal.dat` 共 12 份。
  - `-SelfTest`：只跑這組判定的合成跨日正例與負控，不啟動 Gradle 或 Minecraft（仍照常核 `-Gradle` 路徑存在與 `-EvidenceRoot` 規則）；合成 log 放在系統暫存目錄，結束即刪。6 例：跨日正例 `runtime-log-cross-day`（exact stack 與第一則 ERROR 在午夜前的輪替檔、停寫 ERROR 在 `latest.log`）；前提 `runtime-log-latest-only`（只讀 `latest.log` 必須 `M4_PENDING_STACK：首次exact拒寫不符`）；負控 `runtime-log-pre-phase-archive`、`runtime-log-stack-missing`（`M4_PENDING_STACK：首次exact拒寫不符`）、`runtime-log-corrupt-archive`（`M4_PENDING_RUNTIME_LOG：…`）、`runtime-log-rotated-extra-error`（午夜前的輪替檔多一則 ERROR，`M4_PENDING_STACK：存在額外ERROR或缺少原生存檔的停寫ERROR`；只讀 `latest.log` 時這一段看不到）。每例輸出一行 `M4_PENDING_SELFTEST <PASS|KILLED> <case> <預期>`，最後一行是 `M4_PENDING_SELFTEST_DONE PASS cases=6 negatives=5`；不符時丟 `M4_PENDING_SELFTEST_MISSED：…`。
- run-all（`run-all.ps1`，盤點 A3）：
  - `recovery` step 先跑 `m4-recovery-probe.ps1 -SelfTest`，再跑原本的 25 個 phase；SelfTest 失敗時 step 直接失敗，不會跑 phase。
  - `summary` step 的 `readback-fault` 區塊：必要原件多 `runtime-log.json`、`runtime-full.log`（共 12 份，含 `pending-journal.dat`）；ERROR 恰兩則、其中一則含「需要重啟伺服器才能收斂」、`Exception stopping the server` 0 次的核對，改讀 `Read-GateRuntimeLog -Evidence <pending 目錄>` 的串接結果（重驗 piece 與 SHA），不再讀單一 `latest.log`。條件不變。
- M6 gate（`gates.ps1 -Mode M6GameTest`，run-all 的 `m6-gametest`；盤點 B2）：傳給 `m6-ci-gametest.ps1 -VerifyOnly` 的 `-RuntimeLog`，由 `execution/runtime-logs/latest.log` 改成同一個 gate 已產生的 `execution/runtime-full.log`（只改這一行）。`Assert-M6Runtime` 的「`M5_UNIVERSE_SUITE_END` 不得出現」「節流結束列恰一行」因此也看得到午夜前的內容。連帶地，`m6-summary.json` 的 `logSha256`（`m6-ci-gametest.ps1:143` 取 `-RuntimeLog` 的 hash）在 run-all 的 M6 gate 裡變成 `runtime-full.log` 的 hash：沒有跨日（只有一個 piece）時和 `latest.log` 相同，跨日時不同。手動 oracle `m6-refresh-seal-check.ps1`（不在 run-all／CI）的 `LOG_HASH`（:28-29）拿 `execution/runtime-logs/latest.log` 的 hash 比這個值，所以 gate 跨日時會以 `LOG_HASH` 失敗（M9 Step0b 審查 M-2；列在 M9 note 的技術債表）。
- `ci-rule-check.ps1` 的 M7 fixture：`m7-ci-gametest.ps1` 現在 dot-source `gate-evidence.ps1`，所以 fixture 複製到 `fixture/scripts/verification/` 的清單多了 `gate-evidence.ps1`（第 20 題）；`raw/runtime/current/` 隨整個 root 的 `raw/` 一起複製。fixture 的子程序把 `GITHUB_SHA` 設成 repo 目前的 HEAD（`git rev-parse HEAD`），step 原文以 `-ExpectedHead $env:GITHUB_SHA` 驗，所以給的 root 必須是在目前 HEAD 產生的：`inputs.json` 的 `head` 不同時，正例與 `-Mutation` 負例都在第一道 `M7_INPUT_IDENTITY` 就失敗，負例看不到原本要驗的錯因。加上舊 root 不能再驗（見上），`8a1929e` 之後要以同一個 HEAD 產生的 root（例如最終完整回歸的各段 root）重跑。
- 仍會變弱、沒有改的 3 處（已知限制；第 16 題的選項說明只改上面幾支）：都經 `m6-ci-gametest.ps1` 的 `Assert-M6Runtime` 讀單一 `latest.log`，跨午夜時「`M5_UNIVERSE_SUITE_END` 不得出現」與「節流結束列不得多於一行」只看得到午夜之後。兩個標記都只在停服時寫出，幾乎一定落在最後一段，實際風險低（盤點的推論，未實測）。
  - B3：`ci-rule-check.ps1:164` 的 M6 fixture 只把 `-M6RuntimeLog` 一個檔放成 `run/gametest-m6/logs/latest.log`（run-all 的 ci-rule 傳 `gate-m6-gametest/execution/runtime-logs/latest.log`，輪替檔不進 fixture），再執行 `build.yml:929`（Ubuntu 案是 :591）的 step 原文；影響 run-all ci-rule 的 `windows-m6-green`、`ubuntu-m6-green` 與 7 個 `main-*-red`。
  - B4：`build.yml:917`，CI `windows-native` 的「Windows M6 JUnit 與獨立 GameTest」（launched，讀 `run/gametest-m6/logs/latest.log`）。
  - B5：`build.yml:929`，同一個 job 的「確認 Windows M6 精確集合與隔離」（`-VerifyOnly -RuntimeLog run/gametest-m6/logs/latest.log`）。
  - B4、B5 跑在 CI runner（UTC），只有在 UTC 午夜（本機 08:00）前後執行時才會碰到。Ubuntu `build` job 的同類讀取（`build.yml:584`、`:591`）依「Windows 優先驗證」只列不計。不在 run-all／CI 的 `m6-refresh-seal-check.ps1`（M6 S1a 的手動 oracle）也只讀 `latest.log`，沒有改。
- 其他已知限制（M9 Step0b 審查的 Minor，都列在 M9 note 的技術債表，沒有改程式）：
  - gzip 截斷不驗（審查 M-1）：共用的 `gate-evidence.ps1` 的 `Read-GateLogBytes`（:31-39）解壓輪替檔時不檢查 gzip 的結尾框架；審查以截斷 8、16、200 bytes 實測，都不丟錯，內容被靜默縮短，「不得出現」「恰 N 則」這類判定會變弱。這是既有共用碼，不在第 16、20 題允許修改的檔案內；比 Step0b 之前完全不讀輪替檔仍是較嚴。
  - 長路徑（審查 M-3）：本工作樹的 run-all 證據路徑最深約 297 字元、SelfTest 複本約 266 字元，超過 260。本機 `LongPathsEnabled=1`，實跑沒問題；不支援長路徑的工具（例如退役工作樹時的 `git worktree remove`，`core.longpaths` 未設定）可能失敗。
- 「完整回歸不得跨本機午夜」（controller 的執行規則）**已於 2026-12-10 取消**：`8a1929e` 的一席審查 C0／I0／M6，同 SHA CI 48489086329（head `7974b06`）的 Windows 各 job 全 success（M9 note 最上方的「最新」節）。程式面會誤判失敗的三處都已改讀當次日誌，但跨日只有合成的正例，真實跨午夜沒有實跑；之後若有完整回歸真的跨過午夜、又因讀 log 失敗，保留原判、恢復這條限制並回報使用者。
- 驗證（`8a1929e` 當時，原始輸出在 M9 SDD `step0b/raw/`）：m4 `-SelfTest` 6 例 PASS；EntryTrip 段 launched `M7_VERIFIED PASS gametest=14`，`-VerifyOnly -SelfTest` 41 例都符合預期；M4 `-Only readback-fault` PASS；M6 gate `M6_SUMMARY PASS`；5 個變異都被具名錯因抓到。沒有實跑：完整回歸、真實跨午夜、CI、Ubuntu 路徑。`ci-rule-check.ps1` 的 M7 fixture 第一次在 HEAD `a47ff6f` 以 `52ef854` 時產生的 EntryTrip root 跑，正例與 `-Mutation drop` 都以 `M7_INPUT_IDENTITY` FAIL（root 的 head 不是目前 HEAD，見上），原判保留；之後在 HEAD `b196b71` 新跑一段 EntryTrip（`M7_VERIFIED PASS gametest=14 launched=True`，86 秒），以它的 root 重跑：正例 `verdict=PASS`，`-Mutation drop -MutationTarget m7exploresealgametests.permanent_general_seal_releases_root` 以 `M7_GAME_SET` FAIL，fixture 的複製清單有 `gate-evidence.ps1`。必填的 `-GameTestXml`、`-M5GameTestXml`、`-JUnitDir` 在 M7 路徑（:91-147）不會被讀，傳字面值 `UNUSED-IN-M7-PATH`。一席審查 Approved with minor，C0／I0／M6（M9 SDD `step0b/review.md`）。

## 目前採計的預期結果（M5）

M5 最後採計的本機 `run-all.ps1` 基準為乾淨 `6b116e60c0865000b5381740146aa4c54428297e` 的 `run-all-e32343e8bd034936aee50b9b3db48a1f`，原 console 精確 `END ALL exit=0`；已驗 CI 固定 `f99ce66132dbe4b7d4aff6719ef95bdf8486eac0`／run40079019075。M5 已整合並建立 tag；原 ignored runtime 資料依指定工作樹退役裁示不另備份，摘要與 hash 見 [M5 實作紀錄](../../docs/implementation-notes/2026-10-01-m5-collapse-passage.md)。本段於 M6 接手時更正舊導覽；沒有重跑 M5，也不代表 M6 新行為已通過。

| 項目 | 已採計基準 |
| --- | --- |
| default GameTest | 179/179，其中 `_windows` 89；0 failure／error／skipped |
| legacy、M5 GameTest | legacy 1/1；M5 60/60 |
| per-test Universe receipts | default 56＋legacy 1，全部 exact PASS |
| JUnit | 666，0 failure／error，2 skipped；Windows checkpoint 17 實際執行 |
| batch 範圍 | default、legacy、M5 的 XML 與屬於各 run 的宣告集合相符 |
| main-only、M3、M4 | main-only PASS、testmod 命中 0；M3 lifecycle 4＋transfer 5；M4 recovery 24/24 |
| M5 collapse probe（`m5collapse=`） | 69 phase、31 HALT，各 phase 獨立 JVM；halt／final receipt 與 launcher 對上。此 probe 只由本機 `run-all.ps1` 執行，不在 GitHub CI |
| 本機 CI 規則 | Windows、Ubuntu 兩個 step 都 PASS；它不是 GitHub runner 的替代證據 |
| JAR | release 432 entries（385 classes）、sources 226；testmod／gametest／probe 命中 0（production `ModPresenceProbe` 例外） |

W12 已驗證第二次 SEALED 的退避加倍：`INITIAL_TICKS＋6 < d ≤ 2×INITIAL_TICKS＋6`。F1a 的短期 smoke driver／核對腳本未 tracked（U5），不能以本目錄的 tracked harness 重現其全部步驟。已知偶發與 root 保留規則見 [handoff §6](../../docs/handoffs/2026-10-21-m5-wrapup-to-m6-codex.md)；遇到跨午夜 log 輪替，比對須涵蓋同次啟動的兩段。

## 來源對照

原始檔都在 `.superpowers/sdd/2026-09-21-m4-candidate-doors/`，保持原狀未修改。

| tracked 檔 | 原始檔 | 原始檔 SHA-256 | 相對原始檔的改動 |
| --- | --- | --- | --- |
| `gates.ps1` | `task9-gates.ps1` | `34eaecabf9d4685771d53482130c04d496bbdf3e396f6c2d6fc06055249851e8` | 路徑與參數化；gate root 改名 `gate-<Label>-<GUID>`，輸出 `GATE_ROOT=`；移除 `RedOwner` 模式（Task 9 owner 修正前的一次性 RED；現行 testmod 已接受 evidenceOwner，該 RED 的前提不再成立）；classload／m4-boundary 只複製本次觀察到的 JVM PID（整合審查 R1 指定併入本 task）；`-Mode` 必填，`-Label`／`-Only` 加輸入驗證。M5 F3c：新增 `M5GameTest` 模式；三個 GameTest run 加上 XML 新鮮度與 batch 範圍核對，M5 run 改核對逐 test 的 catalog 增量。F3c fix round 1：增量以 digest 串接、核對 suite 結束時的 catalog；宣告掃描先去掉註解行 |
| `main-oracle.ps1` | `task9-main-oracle.ps1` | `7175c03aff38e3c600e06c75248f3a81c660b6a671bbe142c627a54e48bba96b` | 只改 repo root |
| `m4-recovery-probe.ps1` | `run-m4-recovery-probe.ps1` | `00fca9fe186d5efac7d6df5d30dd7503c15d0d37f8a8b718977faccdb0bb0874` | 路徑與參數化；彙整 JSON 改寫到 `-EvidenceRoot`，已存在時拒絕覆寫 |
| `ci-rule-check.ps1` | `ifix3-ci-rule-check.ps1`（取代 `ifix2-ci-rule-check.ps1`） | `279b7b9f46d729ec78bfe72de0e201c09d84a772c50d99751c6e0614f4ded808` | root 改為 `-EvidenceRoot`；輸出標記 `CI_RULE`；注入的失敗訊息改為「CI 規則檢查刻意注入的失敗」；`-Label` 加輸入驗證。M5 F3c：必填 `-M5GameTestXml`，fixture 同時寫入兩份 XML；新增 `-MutationXml` 與 `-SourceMutation rename-windows` |
| `runtime.init.gradle` | `task9-runtime.init.gradle` | `40cccdea23acc6520e92ab03198acd2881132b54962dfca53216e4679dbe75e0` | 只加註解 |
| `probe.init.gradle` | `task9-probe.init.gradle` | `3d14ca4f399a8cc75797b12f4d38c73b02ca149500ef024c53f212634e3c678d` | 只加註解 |
| `run-all.ps1` | `ifix4-final-green.ps1`＋`ifix3-build-summary.ps1` §1–§8 | `dcdc2bbbd7c7461cea3712c0f4bc3e67c91d033437c6ee8f2d82464ffdd2b53d`／`63de6da09187a39a4f4b2f472daa2143bca78ff36ae98d6b0daa5b659fab7bc5` | 原本以名稱前綴在 SDD 目錄取最新建立的 root，改為在本次 run root 內要求恰一個；CI 綠燈結果改為 `verdict` 非 PASS 即失敗；summary 去掉該輪固定數量與一次性 RED/GREEN 核對，只保留通用不變式並輸出數字；核對執行前後 HEAD 相同。原 summary 另有幾項核對沒有保留：tracked 變更即失敗（改為 `STATUS` 行與上方採計規則）、workflow 必須等於 HEAD 版本、`M4CandidateDoorGameTests` 每個 `@GameTest` 都呼叫 begin、非 Windows gate 的案例白名單、`Set-StrictMode`。M5 F3c：新增 M5 GameTest 步驟；CI 規則同時讀 M5 XML；summary 加上 M5 XML、三個 run 的 batch 範圍與 M5 oracle。F3c fix round 1：CI 綠燈結果必須沒有 mutation／sourceMutation；summary 加上 suite 結束的核對。M5 F6-1：新增 M5 collapse probe 步驟；summary 加上 collapse 彙整的核對（chain、phase、預期的結束與窗口，獨立 JVM，receipt hash） |

## 未 tracked 的腳本

下列檔案被 tracked 文件引用（含 `ifix*-gradle.ps1` 等 glob 寫法），或屬於 AGENTS 要求盤點的 `.tools/`；它們是特定一輪的一次性腳本、已被上表取代，或已不適用目前 code，所以不 tracked。原始檔留在原處；路徑相對於 `.superpowers/sdd/`（`.tools/` 除外）。

| 檔案 | SHA-256 | 不 tracked 的理由 |
| --- | --- | --- |
| `2026-09-21-m4-candidate-doors/ifix2-ci-rule-check.ps1` | `81aba12a98f7f2ef1e0f6c7dded500631abfccf6968849612c63d752853c9153` | 被 `ifix3-ci-rule-check.ps1`（→ `ci-rule-check.ps1`）取代，後者多了 SourceMutation |
| `2026-09-21-m4-candidate-doors/ifix1-build-summary.ps1` | `6767126e35e6b977c57ddc4cbbdda9bc6efa353b16e9e70e21906a23a31cc28a` | round 1 一次性彙整，寫死該輪數量與 RED/GREEN roots |
| `2026-09-21-m4-candidate-doors/ifix2-build-summary.ps1` | `253678540c8461d64684ceb847da8213a0151b7f23a2d83f95f892f9a1009933` | 同上（round 2） |
| `2026-09-21-m4-candidate-doors/ifix3-build-summary.ps1` | `63de6da09187a39a4f4b2f472daa2143bca78ff36ae98d6b0daa5b659fab7bc5` | 同上（round 3）；通用核對已併入 `run-all.ps1` summary |
| `2026-09-21-m4-candidate-doors/wfix1-build-summary.ps1` | `ca074270b6dfbf1d4924db8a914dbaf3968f2ff8aeef8d4ab57867fd6f871f1e` | M4 whole-branch fix1 一次性彙整 |
| `2026-09-21-m4-candidate-doors/task10-phase2-verify.ps1` | `7aed86be691b3cf128255a323c720ccf46a77f5489f2ca099209fb3b1f9281ec` | Task 10 一次性核對，寫死 `752ada1` 與當時 roots |
| `2026-09-21-m4-candidate-doors/ifix1-gradle.ps1` | `cf5ecb5868031bb79dc8f4fd32c527ec41028f89a986dc165d42d1288086febf` | 只包一層 Gradle 編譯／JUnit 呼叫並記錄 console，focused 測試可直接用 Gradle 或 `gates.ps1 -Mode Windows` |
| `2026-09-21-m4-candidate-doors/ifix2-gradle.ps1` | `7c9ed4d959f1d88c905bb66018ed4885250d773b553f707019c4e90971cf5bad` | 同上 |
| `2026-09-21-m4-candidate-doors/ifix3-gradle.ps1` | `7b2241ba9542272f36fcb543714359eff0aef84a9c39be4f34874598bcb2f152` | 同上 |
| `2026-09-21-m4-candidate-doors/ifix1-final-green.ps1` | `d414e20e92a90466bfe91fdd000d2acd648af617edb35d9415ba71e895ac02a3` | 該輪 wrapper，寫死 label 與 console 名稱；由 `run-all.ps1` 取代 |
| `2026-09-21-m4-candidate-doors/ifix1-final-green2.ps1` | `f6a2570ae173de1b21589ce5d478edefa9ad8e51d4d51f7400962d329eecb276` | 同上 |
| `2026-09-21-m4-candidate-doors/ifix2-final-green.ps1` | `34d4ead3b41c783f7c29b27054dd10b6bf610d7e61b83f1595ba98bfa5fd3c26` | 同上，另含該輪 CI mutation 組合 |
| `2026-09-21-m4-candidate-doors/ifix3-final-green.ps1` | `b7afb1245db37cfeb80172d795e416eaa039a27698988d356f077b108e411455` | 同上，另含舊 workflow（`e20cd9d`）對照 |
| `2026-09-21-m4-candidate-doors/ifix4-final-green.ps1` | `dcdc2bbbd7c7461cea3712c0f4bc3e67c91d033437c6ee8f2d82464ffdd2b53d` | 一般化為 `run-all.ps1` |
| `2026-09-21-m4-candidate-doors/wfix1-final-green.ps1` | `6a7c420945060d017c8a2d8891f46c62c1a2dbba4f9b30a0bede74dea7627d2e` | M4 whole-branch fix1 wrapper；由 `run-all.ps1` 取代 |
| `2026-09-21-m4-candidate-doors/wfix1-final-green2.ps1` | `89fa90b826a7caf286cf25311ebf2ca9b53a10f34bc0822a055adc4f07560f2c` | 同上（M3／recovery 續跑） |
| `2026-09-21-m4-candidate-doors/task9-fix1-green.ps1` | `1ee5a74380c375ccc84334aca51b9f8f2911167b6134f595ea2c2a3eeac5cf9b` | 兩行 wrapper，寫死 fix1 labels |
| `2026-09-21-m4-candidate-doors/task9-fix1-oracle-fixtures.ps1` | `a7e9277efdaffd78aa8ac4e394514136767c753e111ee52e13107aa17f89ebf2` | main-oracle 的一次性負向 fixture，來源寫死某個歷史 gate root |
| `2026-09-19-m3a-dynamic-universe-backend/run-gate-a.ps1` | `55c2e883f842020ae485334e03eb0a4d85d5c40a93ab7c83c398c1a57b333ddc` | 需要每個 nonce 預先匯出的 Loom runtime JSON，GateB 寫死 nonce 與 receipt hash；同樣 4 phases 已由 `gates.ps1 -Mode M3`（Gradle `runM3Universe`）取代 |
| `2026-09-19-m3b-server-transfer-readiness/run-transfer-probe.ps1` | `65f018604ff3414833ad16af93c8f3a444b49119b53b256ce3a615d314237609` | 需要預先匯出的 runtime JSON；transfer 5 phases 已由 `gates.ps1 -Mode M3` 取代，各 phase 的結果判定由 probe 內 `require` 決定 receipt status |
| `.tools/m1-server-smoke.ps1` | `5cf237004616bf1622299d03e1776d456fbf9a1f9fc35005b5f5894460ba9438` | M1 時期 smoke：直接在現有 `run/server` 世界放方塊、沒有 fresh move／restore，且讀固定的 `m1-smoke` 存檔；由 `gates.ps1 -Mode Main` 與 GameTest 取代 |
| `.tools/read-m1-registry.py` | `ce3407f0f76cd76a4ff7dd48c413ed0940d9ea9b74cc14b5354dbfaf1527789f` | 斷言 registry `SchemaVersion == 1`，目前 `ChamberRegistryState` 是 schema 2；沒有 tracked 文件引用 |
| `.tools/m12-lighting-audit/lambdynamiclights-3.1.4+1.21.1.jar` | `c91de6935c866c85a68f96ac051dabae6a23b402e345b7141b6fb3c39998612b` | 第三方 JAR 的唯讀 audit 副本，不是腳本；建置以 `gradle.properties` 的 SHA-512 從 Maven 解析 |


### M6 Task12：正式玩家 random NEW 與原生鏈驗證入口

`m6-universe-probe.ps1 -AllEnabled` 現在宣告九條鏈、27個phase：原七鏈21phase（`native-seed-diagnostic` 2、`catalog-readback` 4、`native-seed-functional` 2、`intent-allocation` 3、`partial-overworld` 4、`same-seed-restart` 3、`same-seed-amplified-restart` 3）全部保留，新增 `profile-restart`（normal→amplified）與 `profile-amplified-restart`（amplified→normal），各 `source,new,restart` 三phase。DIAGNOSTIC2／FUNCTIONAL25；每鏈獨立fresh owned root。這是Task14候選宣告，尚非本機／CI通過紀錄。`run-all.ps1` 依實際 `native.phases` 動態計數。

Task14的新session採policy3/family0，random／same-seed／toggle依固定hash等權重取餘數；既有checked policy1/2不升版。兩toggle鏈保留真玩家入口與兩端凍結權威；actual CARVERS仍固定chunk1024,1024的1440 rows，跨preset block須有差異、各側new→restart block與stored biome exact。原same-seed兩鏈仍跨側exact。toggle不要求跨preset biome／structure bbox相等，各側structure非空及重啟exact；final FEATURES完整rows/hash/差格只診斷。target native consumer exact、canonical source僅既有seed/settings/runtime identity/CARVERS coverage，不冒雙側consumer。新增兩鏈SelfTest保留原277案例並增加新負控；現完整479反例（277＋202）與末baseline皆保留。2026-11-10裁示：CI SavedSummary SelfTest步驟改900秒（15分鐘）；本機主控既有inline owned-child wrapper同步900秒、每次新nonce保存launch／來源SHA／elapsed／exit及完整結果，超時保FAIL。run-all直接呼叫本身沒有內建300或900秒guard，不新增tracked wrapper。兩次原300秒BUDGET_FAIL保原根原判；兩處效能WIP已撤回，維持cdb功能版，不再效能優化。Task R若新增native鏈先估整套SelfTest，超900先回報，不自行加時。

新增focused命令（每次新label；正式native須clean candidate pin）：

```powershell
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite GameTest -Batch m6_universe_profile,m6_universe_profile_entry -Label t14-profile
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite Probe -Chain profile-restart -ExpectedMode FUNCTIONAL -Label t14-normal-toggle
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite Probe -Chain profile-amplified-restart -ExpectedMode FUNCTIONAL -Label t14-amplified-toggle
```


正式玩家鏈請直接執行：

```powershell
pwsh -NoProfile -File scripts/verification/m6-universe-probe.ps1 -Chain intent-allocation -ExpectedMode FUNCTIONAL
pwsh -NoProfile -File scripts/verification/m6-universe-probe.ps1 -Chain partial-overworld -ExpectedMode FUNCTIONAL
pwsh -NoProfile -File scripts/verification/m6-universe-probe.ps1 -Chain same-seed-restart -ExpectedMode FUNCTIONAL
pwsh -NoProfile -File scripts/verification/m6-universe-probe.ps1 -Chain same-seed-amplified-restart -ExpectedMode FUNCTIONAL
pwsh -NoProfile -File scripts/verification/m6-universe-probe.ps1 -AllEnabled
pwsh -NoProfile -File scripts/verification/m6-universe-probe.ps1 -VerifySummary <AllEnabled-summary.json> -ExpectedHead <sha> -SelfTest
```

Task13 的兩條 same-seed 鏈各以 canonical normal／amplified 為來源，執行 `source,new,restart` 三個獨立 JVM；都走真玩家、艙、槓桿與正式選門。玩家建築／修改位於 chunk128；原地形樣本仍在 chunk31..33，source phase 的來源九格、new phase 的兩側十八格須先通過 holder／raw entry 未生成前置。驗證範圍是固定配置與原始樣本區，保留 1440 格 block／biome、非空 structure、建築及雙向修改隔離、重啟 exact 收據；不外推任意玩家生成歷史。

latest.log 跨午夜（M7 T7-3 Step 0；使用者 2026-12-01 M7「T7、T8 收斂」裁示第 6 條明定本檔與 `m7-home-probe.ps1` 一起改，取代 M7 T1「本檔不改」對這一處的約束）：每個 phase 的 `M6_NATIVE_BEGIN`／`M6_NATIVE_END` 改讀本 phase 的當次日誌（`Read-M6PhaseRuntimeLog`，沿用 `gate-evidence.ps1` 的選取；做法、證據檔與 `identity.status` 的定義同「M7 home probe」節的跨午夜說明），讀取失敗是 `M6_RUNTIME_LOG_READ`，行數不符仍是 `M6_RUNTIME_LOG_IDENTITY_MISMATCH`（訊息另帶 `BEGIN=… END=…`）。`-VerifySummary -SelfTest` 另跑合成 log 的跨日正例與 3 個負控（`negativeChecks` 多 3；不符時 `M6_RUNTIME_LOG_NEGATIVE_MISSED`）。

原生鏈僅支援 Windows。Ubuntu 使用 `m6-ci-gametest.ps1 -Platform Ubuntu -CheckUnsupportedNative` 留下具名 `UNSUPPORTED` 拒絕收據，這不是 Ubuntu 原生鏈 PASS；JUnit／GameTest 仍按各自的平台矩陣驗證。

2026-11-08 本機 WIP 候選實測：base HEAD `5e9dc8fb7a2274858dc874ad517114bdf7cd014b`，`.superpowers/verification/m6-native-run-c9eb67b128a4421a87954f6b25e1ba4f.json`（SHA-256 `DAB08FAEFD918512DEDE43D2CE01CB1056969135D180BF4EA250372368F19DD4`）為 `AllEnabled` 七鏈／21 phase PASS；同摘要的 `-VerifySummary -SelfTest` 為 PASS，`negativeChecks=255`。本筆只採計本機原生鏈；GameTest、完整 `run-all`、CI 與人工驗收各自採計，歷史 FAIL 原判保留。

IA 為 `intent,allocation,restart`；PO 為 `intent,catalog,partial,restart`。兩者都由真玩家、實體艙與拉桿進入正式 session／candidate batch，從該 batch 的 NEW 走正式側門選擇，沒有手工 session receipt。PO 的 `partial` 僅在正式 `ServerWorldEvents.LOAD` 同步窗口：checked EAGER、runtime MATERIALIZING、ACTIVE 空且 discovery 尚無該 U；固定一個 chunk 正式存檔、raw MCA 地形對讀與 SHA-256 manifest 完成後 halt77。超過 60 秒、窗口返回或沒有可驗的 partial storage 都是 FAIL，不能改下一 tick 重判。外層還在重啟前核原檔 hash，重啟後才驗 ACTIVE、原地形與唯一 discovery。

`-VerifySummary` 只讀已保存收據，不啟動 JVM；核 exact chain／phase／mode／schema、PID/startupNonce、exit、receipt/preservation hash、跨 phase frozen identity 與 partial 重啟證據。`-SelfTest` 使用記憶體副本破壞 manifest、receipt、restore 和 hash，確認同一份 oracle 拒絕。`run-all.ps1` 與獨立 Windows `m6-native` CI job 都呼此入口；`ci-rule-check.ps1 -M6NativeSummary ... -NativeMutation mode|schema|chain|phase|receipt|restore|hash` 在 fixture 複本執行 workflow 原文，不能把本機 fixture 當遠端 CI 結果。

flat GameTest 的 `m6_universe_random` 分別驗正式 ARMING policy3／family0（Task14；歷史policy1/2案例ID保留）、未知來源 NEW 的確切拒因與安全返還，以及 resolver 的 SOURCE／EXISTING／legacy 控制組；不冒 normal source snapshot 或玩家跨 JVM 功能證據。NEW 診斷只輸出 DoorKey、bucket 與 CandidateId 再 SHA-256 fingerprint，不輸出 raw CandidateId、entropy、material 或 seed。

### M6 Task7：原生seed/settings診斷（DIAGNOSTIC，歷史範圍）

正式入口為m6-focused.ps1 -Suite Probe -Chain native-seed-diagnostic -Label <label>；底層m6-universe-probe.ps1 -AllEnabled的tracked manifest在Task7當時只有此chain。每次新建run/m6-universe-<nonce>，baseline與save-reopen各一個新JVM/startupNonce；phase3分鐘、idle90秒、M6區塊60分鐘。失敗root保留，不重跑同nonce。Task7起本機run-all真跑全部已啟用鏈；Task12才新增遠端Windows native job，現有雙平台GameTest CI不代表此鏈已遠端驗證。

receipt固定m6ProbeSchema=1、expectedMode=DIAGNOSTIC、chain/phase/nonce/startupNonce與exact PID/start time。兩個schema1 U以正式catalog checked提交、讀回及backend物化；重開由正式lifecycle恢復。canonical Overworld/Nether/End為控制組。每world分開保存重複getSeed、StructureLocator.seed、structureSeed/concentricRingSeed、BiomeAccess的hash seed、實際NoiseConfig固定四點finalDensity/temperature/vegetation raw double bits，以及相同設定/save seed重建控制與biome樣本。另以有界唯讀worker核相同seed/noise/biome，不把它冒稱自然chunk生成壓測。兩U只有不同UUID/allocationOrdinal；allocateOverworld的第二參數是配置序號，schema1沒有seed欄位。本task未請求或保存獨立seed，功能RED是目前不具獨立seed能力的觀察，不能證明factory忽略seed入參；Task11才以真schema2 catalog seed驗證獨立功能。

randomSequences用object ==確認canonical共用owner、記實際seed與group；只消耗nonce專用quantumchamber:m6_native_diagnostic/<nonce>序列，以獨立控制序列核baseline與重啟後連續值，不碰一般loot stream。newWorldStillReadsSaveSeed/newWorldSharesCanonicalRandomSequences是舊行為觀察；newWorldHasIndependentSeed/newWorldHasIndependentRandomSequences持續為具名功能RED。-RequireIndependentSeed明示要求獨立seed，會在兩phase正常stop、JVM退出及session.lock釋放核對後回M6_FUNCTIONAL_RED；原DIAGNOSTIC receipt保留，沒有把診斷鏈改成FUNCTIONAL。Task11用另一條native-seed-functional鏈才驗新功能。

所有M6 property完全缺席時testmod入口安靜關閉；部分缺失、未知chain/phase、混用mode或M4/M5/GameTest flags具名拒絕。probe-common可選ExtraProperties只接受M6的Chain/ExpectedMode完整配對；未指定時M4/M5原參數向量byte exact，m6-harness-safety-check.ps1 -Case optional-probe-properties驗證。native root完全全新，不移動既有world；preservation.json明列existingWorldsMoved=0、existingWorldsChanged=false、retainedRoot=true，不冒稱已刪除還原原本不存在的root。

固定1.21注入交接：ServerWorld.getSeed()J每次讀global SaveProperties；ServerWorld constructor的275–331已同步建chunk manager，418–430又直接讀GeneratorOptions.getSeed()J，432–476建StructureLocator。ServerChunkLoadingManager constructor的193–293先由world.getSeed建立NoiseConfig與placement calculator，302之後才建worldgen executor；此時world instance尚未正式註冊，不能只在world map登記後修seed。factory傳入的BiomeAccess seed另經hashSeed；NoiseConfig與實際BiomeSource消費鏈分開。RegistryWrapper版StructurePlacementCalculator.create使用同入參保存structure/ring seed，Stream版ringSeed為0，probe逐world核實際值，不將所有seed層混稱相等。

Task11須處理exact server＋world key＋catalog descriptor的持續owner，以及constructor直接global讀取；不得替換全域SaveProperties、registry或canonical DimensionOptions，不得只用短暫constructor context。schema1 properties各是新UnmodifiableLevelProperties wrapper，但其SaveProperties/main properties delegate仍canonical；schema1 randomSequences亦原樣共用，本task未改production。ServerWorld constructor完整descriptor為(Lnet/minecraft/server/MinecraftServer;Ljava/util/concurrent/Executor;Lnet/minecraft/world/level/storage/LevelStorage$Session;Lnet/minecraft/world/level/ServerWorldProperties;Lnet/minecraft/registry/RegistryKey;Lnet/minecraft/world/dimension/DimensionOptions;Lnet/minecraft/server/WorldGenerationProgressListener;ZJLjava/util/List;ZLnet/minecraft/util/math/random/RandomSequencesState;)V。

End family留Task16：ServerWorld constructor504–526同時要求key==World.END與dimensionType THE_END才建dragon fight，529–549讀global getDragonFight，saveLevel()V再寫global setDragonFight；custom End需同時處理建立條件與雙端持久owner。本task只記原版owner與canonical控制，不宣稱family隔離。worker ChunkGenerating使用own context world的noise/calculator，carve另讀world.getSeed；server-thread /place的PlaceCommand.executePlaceStructure亦同步讀getSeed/noise再createStructureStart。固定named merged 1.21 JAR SHA256=C3D5432D0538D7750B985E42788484BEE4C63BBFACD7CADD496E940C83DFCEC4；它與runtime common artifact的整JARhash不同。

### run-all的CI工作目錄前置守門

正常run-all與-PreflightOnly都在任何Gradle/gate/world操作前共用同一guard。21個CI label與run-all的`$ciCases`同步，從同一case table供前置檢查與正式consumer；同EvidenceRoot下cwd-map-<GUID>與run-all-<GUID>等長的兄弟目錄，真實建立每個ci-<label>-<GUID>/fixture後以原CI的ProcessStartInfo('pwsh')/GITHUB_SHA啟動exit0。所有projection與ci-cwd-preflight.json永久保留，summary不把它當CI結果。

不猜通用260上限或改registry/global longpaths；Start失敗、非0或process-only子程序超過10秒都以M6_CI_CWD_UNSUPPORTED拒絕，昂貴runtime尚未開始。-PreflightOnly成功只證明當次布局可啟動，不代full。預設EvidenceRoot仍是短.superpowers/verification，SDD僅存pin metadata。m6-harness-safety-check.ps1 -Case ci-cwd-preflight的所有child一律PreflightOnly，保證guard成功或失敗都不進gates/world/遞迴。受限CiCwdProbeTestMode只准與PreflightOnly配對：RootSuccess用已驗既存的磁碟根目錄作effective cwd、StartFailure用明確未建立的唯一cwd，兩者仍是真Process.Start；receipt分列requested/effective/testMode，受控成功不當作原布局可用證明。另以None模式檢查真short layout的21 labels；若run-all的`$ciCases`再變，這兩處計數與safety oracle須同步review。缺配對只由正式純guard安全核對，不啟無停止邊界的child；150秒只是保守的process-only總等待界線，21個各至多10秒的child總和可能超過界線而FAIL，不靠timeout/kill保護world。保留Java前後觀察且不要求既有daemon永遠存活，也支援fresh checkout沒有run/。Task6原深9280失敗保留FAIL，不能用新guard或process-only控制改判。

### M6 Task8B1：設定快照與 profile metadata

8B1 只驗 GenerationSettingsSnapshotTest 與 UniverseProfileRegistryTest：快照五個 exact NBT keys、512-byte 有界編碼、32-byte fingerprint、內建 preset／GenerateStructures byte 0/1、roundtrip／防禦複製，以及 profile 註冊、查詢、重複與凍結後拒絕。正式 snapshot 建立／解析需要 8B2 的 server-bound context 與 canonicalizer，8B1 的 createSnapshot／resolve 保持 fail-closed。

```powershell
pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M6Compile -Label 8b1-compile
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite JUnit -TestClass dev.quantumchamber.universe.GenerationSettingsSnapshotTest -Label 8b1-snapshot
pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite JUnit -TestClass dev.quantumchamber.universe.UniverseProfileRegistryTest -Label 8b1-registry
pwsh -NoProfile -File scripts/verification/run-all.ps1
```

### M6 Task 9：schema5 候選格式與 checked journal

此片只驗格式、權威與手工凍結的 policy1；正式新 session 的 `SuperpositionSession.freezeCandidateContext` 仍使用 M4。M6 NEW 以 8-core 的 server-bound lease 驗來源與目標 `SHALLOW_V1` snapshot，random 目標使用 normal preset 並保留來源 `GenerateStructures`；不把此片當作已啟用獨立 seed 的世界生成。

定向入口是 `m6-focused.ps1` 的完整 JUnit 類別：`CandidateResolverTest` 驗 seed 向量、碰撞修正與 lazy 路徑；`CandidateJournalCodecTest` 驗新舊形狀與版本配對；`SessionJournalSchemaFiveTest` 驗 raw NBT、首次安裝、容量、checked preflight／readback、故障後的不可變 attempt 與重新載入。乾淨候選 HEAD 各跑兩次，完畢再執行完整回歸：

```powershell
$qcSuites = [ordered]@{
    resolver = 'dev.quantumchamber.candidate.CandidateResolverTest'
    codec    = 'dev.quantumchamber.persistence.CandidateJournalCodecTest'
    journal  = 'dev.quantumchamber.persistence.SessionJournalSchemaFiveTest'
}
foreach ($qcRound in 1, 2) {
    foreach ($qcSuite in $qcSuites.GetEnumerator()) {
        pwsh -NoProfile -File scripts/verification/m6-focused.ps1 -Suite JUnit -TestClass $qcSuite.Value -Label "t9-$($qcSuite.Key)-$qcRound"
        if ($LASTEXITCODE -ne 0) { throw '保留失敗 root，查明原因後使用新 nonce。' }
    }
}
pwsh -NoProfile -File scripts/verification/run-all.ps1
```

容量看 XML 的 `T9_*` 計量。4096 是每 session 的候選數量上限；16 MiB 是整份 schema5 envelope 的 `NbtSizeTracker` 解碼預算。全 NEW 測試保留 4096 筆、來源 amplified 219 bytes／目標 normal 213 bytes；此形狀實測 17,258,862，必須在寫前拒絕並維持舊權威。另以相鄰筆數驗預算內的 checked 成功與下一筆拒絕，以較小的 SOURCE／EXISTING 驗 4096／4097 計數界線。這些計量不是壓縮檔大小或 JVM 實佔記憶體；單一 fixture 的鄰近筆數也不是全服固定容量。512／513 bytes 只驗 snapshot 結構邊界，不能把未綁定 provider 當成正式可解析。合法 schema3／4 仍以兩個各含 16384 筆的 session 驗超過 16 MiB 的正式載入與 checked 讀回。

schema5 一旦可能已 atomic move、同次 readback 卻未確認，該 instance 的後續 save 先只讀；只有 exact 舊 checked 權威（含原本已證實的不存在）才能解除。即使讀回 exact 原 attempt，也維持原 `flushedRecords` 並停寫至重啟，不會復活已 abort 的 current。交接時將測試根與 SHA 記入 [M6 實作紀錄](../../docs/implementation-notes/2026-10-24-m6-universe-generation.md)；人工 smoke 與 Task 12 的正式遊戲入口另有門檻。

日誌快取只在 QuantumChamber 取得或儲存自己的狀態時核對物件身分。其他模組若以相同保留鍵呼叫原生 set 或由 get 回填，原生自動存檔可能在下次核對前已覆寫日誌。發現不符就停止本模組寫入；外部即時攔截留待 H5 評估，本輪未驗。


## Task12 normal 選門／故障回歸 scope

`pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M4NormalGameTest -Label normal` 執行13個 `m4_normal_*` batch；`-Batch m4_normal_m4_select_first_wins` 可保留單案focused證據。它們使用原測試方法與真玩家／故障路徑，只驗當次新 session 的 M6 policy3/family0 回歸；舊凍結 policy1 Context 讀回不升版，不宣稱歷史 M4 schema1 活選門。

`gameTestM4Normal` 以 exact `quantumchamber.gametest.m4NormalOnly=true` 在既有 testmod Redirect 選 vanilla normal holder，獨立 `run/gametest-m4-normal`／`build/gametest-m4-normal-results.xml`；default以exact `defaultNormal=true`、M5以 `m5Only=true`＋`m5Normal=true`亦使用normal，legacy、M6仍flat，scope flags互斥。新run沿用 Move-Fresh／Restore-Root、當次XML exact集合、M4 boundary及逐案收據；`run-all.ps1` 的default／legacy／normal收據分流核對。新session與來源preset須通過runtime斷言，不能以flag或名稱冒稱normal。

Windows CI 的「Windows normal 選門回歸 GameTest」真跑新scope，「確認 Windows 原生案例確實執行」以新XML核13案exact集合，移動的requiredM4／M5-default案例按來源歸屬讀normal XML。normal XML與runtime log上傳到既有artifact。Ubuntu只驗嚴格來源宣告，不宣稱執行Windows案例。`ci-rule-check.ps1 -M4NormalGameTestXml <path>` 支援 `-MutationXml normal -Mutation drop|wrong-scope`；後者把測試搬到錯誤default XML，兩者都必須由 `M4_NORMAL_XML_MISMATCH` 拒絕。完整run-all採同表執行這兩個反例與正控制。


Task12 default-normal 窄補：default、normal 專用與 M5 scope 使用 vanilla normal；legacy／M6 保持 flat。既有 TestServer Redirect 明確 `require=1`，啟動一次 `M4_TEST_PRESET` 記錄 defaultNormal／normalScope／m5Only／m5Normal、實際 flatConfig 與 DEFAULT holder generator 身分相符的 normalConfig；gate同時核JVM flags與實際config。default context另以正式provider辨識真normal、policy1/family0。M6 flat unknown NEW拒絕案例不改。

兩平台CI都依本次runtime log驗default／legacy／M5／M6 marker，Windows另核normal專用scope；Ubuntu不冒執行normal13。`ci-rule-check.ps1` 對完整run依XML位置推回同runRoot唯一gate與原件，明列log SHA；受控跨root輸入須明示 `-PresetFixture`，僅驗規則。`-PresetMutation missing-marker|wrong-flag|wrong-config` 只改fixture log，必由 `M4_TEST_PRESET_MISMATCH` 拒絕。先前full的36FAIL不改判；是否全數通過以新root `END ALL` 為準。


Task12 M5 normal 來源窄補：同一 `gameTestM5`／fresh `run/gametest-m5` 保留60案及catalog delta/suite-end串接，只加 exact `m5Normal=true`。兩平台marker均要求m5Only/m5Normal為true、flatConfig=false/normalConfig=true；其它scope不可帶m5Normal。`ci-rule-check.ps1 -PresetMutationScope m5` 可用missing-marker、wrong-m5-only、wrong-m5-normal、wrong-config，分別驗兩旗標與真config；正式來源仍須同runRoot/唯一gate/原log manifest，非fixture外部runtime log拒絕。focused M5須在try追加onlyBatches至JAVA_TOOL_OPTIONS、finally還原，不用不支援M5的-Batch。舊84e M5 59/60 FAIL保判，不能預先稱新full已通過。

Task12 CI preset marker 跨午夜核對：兩平台每個實際執行的 scope，第一個 GameTest 前確認各自 log 目錄為空；事後依當次 `latest.log` 加合法日期 gzip 逐 piece 驗嚴格／寬鬆 marker 總數恰一、六欄 exact，保留壓縮原件與 SHA。Log4j gzip 採固定單 member 解碼，壓縮輸入最多 **16 MiB**、展開輸出最多 **64 MiB**；超限、壞 header／trailer、第二 member、額外尾端、錯名或重複 marker 均具名拒絕。這是 CI 證據讀取上限，不是正式 journal 容量。原 CI run `42313448722` 及截斷 gzip 意外 PASS root 保留原判，新 pin 的兩平台 CI 與 artifact 尚待驗證。

Task12 M4 recovery 現行腳本為25 phase；上表 M5 已採計24/24保留歷史原判。`readback-fault` 唯一用 `EXPECTED_PENDING_RESTART_REQUIRED` 專用 oracle 核未確認寫入後停寫與原檔不變，接續新 JVM `recover→verify`；其餘24 phase仍要求正常 `final.json PASS`。這是現行用法，不代表新 code pin 的乾淨雙focused／完整run-all或遠端CI已通過。

### W10 每輪固定 m5 producer → 現版 consumer

預設 M5 full69 與 `-Only w10` 每輪使用新 nonce：舊 v2 `HALT_ONLY` → `ImportOnly` → 獨立磁碟驗證 `AUTOMATED_PRESTART` → 現版單次 restart。原 67 phase 不變；W10 的舊 HALT row 與新 STOP row 保持各自 root/code/runner pin。自動驗證收據是受審程式的驗證結果，不表示每輪有人審查。`run-all.ps1` 在第一個 Gradle/world gate 前執行 W10 `-PreflightOnly`，最後另讀原件、完整 source 與 copied crash hashes；缺準備即早期 FAIL。

這版固定 Windows 舊 checkout 路徑：`C:/Users/Ben/Documents/minecraft QuantumChamber/.worktrees/m6-w10-m5-producer`。現版 checkout 由腳本位置推導。新機須先經 controller 核准建立該路徑的 **fresh detached checkout**；日常 gate 不自動 fetch、建 worktree 或套 patch。已有世界/evidence/v2 runner 的 checkout 禁止重套或覆寫。

固定身分（四種 bytes 身分不可混用）：

| 項目 | 精確值 |
| --- | --- |
| annotated `m5` object | `15c2943ce37950f468b030c5d194485a328c1705` |
| peeled commit | `a2d2b404329d2574469fca064a663e21fe89f333` |
| tag 原 runner Git blob | `9b2624fcc1dfa77fa756c06505c4332ffc072ee0` |
| tracked `m5-w10-producer-v2.patch` SHA256（LF、含末 LF） | `87019F483ED40F95256300CA4F9318E64873F52414AAC775930D077C66A0CE3C` |
| 套後 runner bytes SHA256 | `6036C012B890080DFD15168B6E90D42856698B062BAA2405BBB44B38F3E7FE7E` |
| runner 內部 diff SHA256（各行 LF 串接、無末 LF） | `54993C33BE32E74FEF571804C91E527C912C721440F8E7B17FEDD3115EA01670` |

唯一載體為旁邊的可讀 `.patch`；`.gitattributes` 精確單路徑 `text eol=lf` 保住 Windows checkout bytes。先核當前 clone 的 tag object/peeled 與 patch SHA，再在已核准且目標不存在時建立 fresh checkout。例如（變數以實際現版 checkout 填入）：

```powershell
$consumer = (Get-Location).Path
$producer = 'C:/Users/Ben/Documents/minecraft QuantumChamber/.worktrees/m6-w10-m5-producer'
$patch = Join-Path $consumer 'scripts/verification/m5-w10-producer-v2.patch'
# 先核 tag、patch SHA、目標 canonical/非 reparse、owner 0；目標已存在就停，不清除。
if (Test-Path -LiteralPath $producer) { throw 'producer 已存在，禁止重建或重套' }
git -C $consumer worktree add --detach $producer a2d2b404329d2574469fca064a663e21fe89f333
# 以下每條皆須 exit 0；先核 detached HEAD、porcelain 空、原 runner blob。
git -C $producer rev-parse HEAD
git -C $producer status --porcelain --untracked-files=all
git -C $producer hash-object --path=scripts/verification/m5-collapse-probe.ps1 scripts/verification/m5-collapse-probe.ps1
git -C $producer apply --check $patch
git -C $producer apply $patch
Get-FileHash -LiteralPath (Join-Path $producer 'scripts/verification/m5-collapse-probe.ps1')
$diff = @(& git -C $producer diff --no-ext-diff --binary HEAD -- scripts/verification/m5-collapse-probe.ps1) -join "`n"
[Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($diff)))
git -C $producer status --porcelain --untracked-files=all
```

最後 porcelain 必須恰為 ` M scripts/verification/m5-collapse-probe.ps1`，所有身份逐字符合上表；不可調預期 SHA 讓文字相同但 bytes 不同的 runner 過關。patch 缺失、CRLF 或末 LF 變動、錯 tag、原 runner 非 tag blob、其他 dirty、重套均拒絕。fresh 重建 proof 與實跑證據分列，當前舊 checkout 能跑不等於新機重建已驗。

```powershell
pwsh -NoProfile -File scripts/verification/m5-collapse-probe.ps1 -Only w10 -PreflightOnly
pwsh -NoProfile -File scripts/verification/m5-collapse-probe.ps1 -Only w10
pwsh -NoProfile -File scripts/verification/run-all.ps1
```

producer 子 shell 固定總上限 10 分鐘，內層 PhaseMinutes=8、IdleSeconds=90。timeout 保存 process/stdout/stderr 與新 root，停止整鏈；無法精確歸屬的程序不殺、不接續 import。每輪以啟動前後 root/evidence 集合辨認唯一新增 nonce，不看 mtime。import 部分失敗或已存在 attempt/result/FAIL 時不得補拷或重送；下一輪重新產新 nonce。已消費 `625a9f816af14087bc50e66896bd137b-w10` 封存原件不可重用。

原規則：舊 checkout 與所有新舊 root 保留至 controller 明確處置；它不適用已退役 `.worktrees/m5-collapse` 的免備份例外，退役前須依 AGENTS 一般規則搬出世界、外部備份 run/證據、SHA256 manifest、可讀性與 lock/owner/reparse 核對。2026-11-12 例外：依 AGENTS「M6／`.worktrees` 退役專屬裁示」，整個 `.worktrees`（含本 producer 與其中封存的 `625a9f816af14087bc50e66896bd137b-w10` 等 root）將以文字紀錄取代備份刪除，紀錄見 M6 note「同類殘留的修正與工作樹退役」節。封存 root 刪除後原件不再存在，防重用只剩程式檢查。實際狀態以 `git worktree list` 與檔案系統為準。
- 刪除之後，任何會執行 W10 preflight 的入口之前（完整或 `-PreflightOnly` 的 run-all、不加 `-Only` 或 `-Only w10` 的 `m5-collapse-probe.ps1`、`m6-harness-safety-check.ps1 -Case ci-cwd-preflight`；CI 不跑這些），要先照上方步驟重建 producer 並核對固定身分。
- 上方步驟的 `$consumer` 是執行重建的現版 checkout；M6 工作樹刪除後，請改在下一個 milestone 的工作樹執行。

W10 的 producer pin 以 PowerShell 擷取 `git diff` 輸出算 `runnerPatchSha256`，結果受呼叫端 console code page 影響；上方重建步驟算 diff SHA 時也一樣。從非 UTF-8 console（例如 code page 950）執行會得到不同的雜湊，W10 會以 `W10_SOURCE_PIN` FAIL。請先 `chcp 65001`，或在 UTF-8 console 執行重建步驟、`run-all.ps1` 與 `m5-collapse-probe.ps1`。CI 目前未執行 M5 跨 JVM W10；遠端 job success 只證實其實跑 scope，不能稱 CI W10 PASS。

### 2026-11-10 M2 offline／pin-cap 自身清理候選

兩案仍各自唯一batch `m2_native_offline`／`m2_pin_capacity`，沒有JVM隔離或新增runner接線；default完整166案仍含兩案。以既有 `gates.ps1 -Mode GameTest -Label <fresh>` 配合process-local `JAVA_TOOL_OPTIONS=-Dquantumchamber.gametest.onlyBatches=<batch>` 可跑單案，逗號連接兩batch可核合併exact XML。`-Batch` 參數只支援M6／M4normal，對本兩案會在launch前拒絕，不能當功能RED。環境只改本process：保存原值、拒重複onlyBatches、append所需選項、finally精確還原，不改OS／setx；後續full／CI不帶subset並核default166與兩案皆在當次XML。offline保原斷言後同UUID真重連、正式返還與release/ack；pin-cap先在原等待界線內等待全Space admission，再核overflow全窗口只含自己，保256合法／257拒、物品真返還與原timeout。`M2_CAPACITY_CLEAN` 僅證當次自有space／租約／journal清除、release已ack；附總liveSpaces／protectedSlots便於核對，不冒full最大slot或已證4096根因。失敗只清自己，原primary與cleanup錯保留，無法安全收尾即停。本機單案與合併targeted已通過；admission與prepare共用原10秒deadline後再核2/2。兩個testmod故意失敗控制保留原錯並完成自身清理，原FAIL不改判；獨立審查／CI與T14完整出口仍待。

## M7 T1：M6同等薄接線（候選，尚未驗）

T1只保兩平台的M7BudgetSpikeTest（合法NBT大小/同bytes bounded raw及decode）與M7PublishSpikeTest（真volume no-clobber硬連結）、真GameTest入口/平台拒絕及M7 CI。T1 native PoC、18列、T2/T3守門/退休額外CI、measurement/shard/aggregate、日期/consumer/ZIP seal與新M7 main-only工具已移除。舊Git、ignored失敗根/原件與判定保留；沒有空矩陣、skip或chains=0成功。

固定M6來源見SDD/t1-m6-equivalence-baseline.md/json：m6-universe-probe.ps1、probe-common.ps1、m6-ci-gametest.ps1對b26b90c/已綠CI43373504422不改。新入口只載gates與M6 GT具名純oracle；Windows遊戲執行沿既有gates/原handle、CIM PID/start/name/nonce token與probe-common身份規則（既有<1ms精度差），不新增argv parser/不可變class/argfile框架。Ubuntu只跑JUnit/GT，沒有新Linuxowner/native/main-only。既有全部M6 required jobs/main-only/斷言/門檻不變。

```powershell
pwsh -NoProfile -File scripts/verification/m7-ci-gametest.ps1 -Platform Windows -Segment Main -ExpectedHead <完整SHA> -GameNonce <32位hex唯一nonce> -OutputRoot .superpowers/m7-current
pwsh -NoProfile -File scripts/verification/m7-ci-gametest.ps1 -Platform Windows -Segment Main -VerifyOnly -SelfTest -ExpectedHead <完整SHA> -OutputRoot .superpowers/m7-current
```

（2026-11-25 起 `-Segment` 必須明確指定，GameTest 也拆成 `Main` 與 `Corridor` 兩段；見下方「M7 GameTest 拆段」。本段其餘文字是 T1 當時的紀錄。）

首次命令一次呼叫兩個JUnit suite與唯一nonce GameTest及兩JAR，fresh root既有就拒絕、不移除世界。OutputRoot先GetFullPath／非reparse／ignored／fresh檢查，所以真CI的相對路徑與本機絕對路徑同樣可用。JUnit與GT的當次XML/log、JAR與SHA/平台/時間保存在同root raw/inputs.json；失敗也先保全已有原件，缺失/過時寫FAIL，不借build殘留PASS。release/sources分角色並沿M6遞迴掃nested JAR，僅保留既有production ModPresenceProbe例外。

VerifyOnly逐檔重讀hash與exact集合，驗codeSHA、真平台、zero skip、actual mod list/pacing，不能當新runtime。SelfTest只改當輪唯一複本：正例不DOM save原XML、不重寫原inputs，drop/skip/wrong-scope/wrong-head/hash各核精確錯因，第一個非預期就停，結尾再重讀原證據。gates -Mode M7GameTest與run-all只接這條路徑，不再含native/main-only影子gate；run-all最後重驗同root summary。

真正CI step fixture仍走ci-rule-check.ps1；M7正例複製同一原XML/inputs/summary bytes，反例只改副本與該副本hash；每例立即核exit、verdict與具名錯因。CI執行新T1 Windows/Ubuntu各4 JUnit/3 GT及封裝/readonly/selftest，原build/windows-native/m6-native全部照跑。本機不假跑Ubuntu。

本輪先一輪純靜態收斂與candidate commit，凍結t1-m6-convergence-batch-plan.md/json，controller核後僅一次窄JUnit+GT+CI正負/readonly自測。禁止native pair/18/39、額外main-only/全class或argfile快照/clean/W10/full/CI/push。首非預期FAIL立即停不fix/retry/續；PASS後也回原同席核新scope C/I0，controller才正常push追同SHA新T1雙平台與全部舊required，CI FAIL不rerun。本輪即使closed仍不開T2。

I2正式reserve錯與32slot反證移T2，不再採T1舊上界；I7超M6殘留不擋、不默認塞T4。T4正式Windows39/78phase維持原十三cut與三門態；日期TODO按使用者提供的Claude重現：object[]多載問題需明確string[]或既有M6方式，再驗3/6/9位秒及錯格式。本輪不重演日期，不把cast當已驗。所有歷史FAIL/UNKNOWN及Evidence3/Native保守3/main-only2等計數不重置。

## M7 home probe（T4 Phase B1：Windows 原生 close 矩陣；B2a：其餘跨 JVM 鏈）

`m7-home-probe.ps1` 是 M7 回程終局的跨 JVM crash／reopen probe（M7 spec §5.3、§9.2、§10、V10；plan Task 4 的 Windows native 固定矩陣）。39 列 `close-{ordinary|sealed|passable}-{cut}`，十三個 cut 逐字為 `before-close, after-close, before-door, after-door, before-checkpoint, after-checkpoint, after-temp-force, before-publish, after-publish, after-readback, after-recheck, before-remove, after-remove`。精確集合同時存在三處：runner 的 manifest 與 `m7-inventory.json` 的 `windows.native` 在 runner 啟動時逐項比對；Java phase 表（receipt 的 `rowTable`）在驗證每一份 receipt 時與 manifest 逐項比對。只放 Windows；Ubuntu 不跑原生鏈，不記 skip 或 PASS。

| 檔案 | 內容 |
| --- | --- |
| `src/testmod/java/dev/quantumchamber/gametest/M7HomeProbe.java` | entrypoint：只有 `quantumchamber.m7home.*` 存在時才建立 runner；`reached` 給 mixin 呼叫，沒啟用時不做任何事 |
| `src/testmod/java/dev/quantumchamber/gametest/M7HomeClosurePhases.java` | phase 表（三門態×十三 cut、群組 A～D 的預期終局）、fixture、halt／final receipt 與斷言 |
| `src/testmod/java/dev/quantumchamber/gametest/mixin/M7HomeCloseWindowMixin.java` | cut 點：`HomeClosure.latch`／`converge` 的交接呼叫，只通知、不改參數與結果 |
| `src/testmod/java/dev/quantumchamber/gametest/mixin/M7HomeReceiptWindowMixin.java` | cut 點：`HomeReceiptStore.publishOrVerify` 內部（B2a Step 0 自上一檔拆出），只通知、不改參數與結果 |
| `build.gradle` 的 `m7HomeProbe` run | Gradle `runM7HomeProbe`，runDir `run/m7-home-<nonce>`，只轉入 `-Pm7Home{Phase,Nonce,StartupNonce,Root}` |

```powershell
pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1                                  # 全部 86 列（close 39＋restart 4＋receipt 4＋corridor 10＋transfer 7＋entry 1＋explore 13＋explore-trip 8；M8 T14 起；M8 T13 起到 M8 T14 之前是 78 列；T7-4 起到 M8 T13 之前是 65 列，T6-7a 起到 T7-4 之前是 64 列，T5-5 起到 T6-7a 之前是 57 列，T4B 起到 T5-5 之前是 47 列）；只要 close 矩陣請用 -Family close
pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -DoorState sealed                # 一個門態的 13 列（CI 分片；三片聯集恰為 39 列）
pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -Only close-ordinary-before-close,close-sealed-after-remove
pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -Family close                  # close 矩陣 39 列（restart、receipt、corridor、transfer 同理）
pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -Family corridor               # corridor 族 10 列（T5-5，見下方「corridor 族（T5-5）」）
pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -Family transfer               # transfer 族 7 列（T6-7a，見下方「transfer 族（T6-7a）」）
pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -Family entry                  # entry 族 1 列 formal-home-trip（T7-4，見下方「entry 族（T7-4）」）
pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -Family explore                # explore 族 13 列（M8 T13，見下方「explore 族（M8 T13）」）
pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -VerifySummary <m7-home-run-*.json> -ExpectedHead <完整SHA> -SelfTest
pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -VerifySummary <m7-home-run-*.json> -ExpectedHead <完整SHA> -RequireComplete   # 分片時以 M7_HOME_NOT_COMPLETE 失敗
pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -VerifyAggregate <ordinary.json>,<sealed.json>,<passable.json>,<restart.json>,<receipt.json>,<corridor.json>,<transfer.json>,<entry.json>,<explore.json>,<explore-trip.json> -ExpectedHead <完整SHA> -SelfTest
pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -VerifyAggregate <close.json>,<restart.json>,<receipt.json>,<corridor.json>,<transfer.json>,<entry.json>,<explore.json>,<explore-trip.json> -ExpectedHead <完整SHA> -SelfTest
```

- 每列一個新的 owned root `run/m7-home-<runId 12 hex>-<列名>`（`probe-common.ps1` 的 `New-OwnedRoot`），兩個 phase 各一個 JVM，phase evidence 在 `.superpowers/verification/m7-home-<nonce>/<phase>/`，已存在就拒絕重跑；root 與原件永久保留。
- `crash`：fresh 世界蓋 A 原艙（不供電，參與者帶 QuantumState 在艙內，以正式 `attemptArm` 登記），物化 B 投影（COMPLETE projection ledger），經正式 journal 入口走到 HOME DORMANT，參與者站在 B 艙內；以正式 `ChamberLifecycleService.setEnabled(false)` 停用 A（`HomeRootFence` checked latch `ROOT_DISABLED`），以原生 `ChunkSaveCheckpoint.save` 做基線存檔（registry 停用、stop latch、B 門初始狀態都落盤）後 arm cut。下一個 tick 由正式 `HomeClosure` 推進，走到該 cut 時寫 `halt.json`（CREATE_NEW＋force）並 `Runtime.halt(77)`。乾淨 halt 的條件：cut 第一次 hit、Java 沒有記下失敗、停服尚未開始、事件序列恰為 cut 之前的前綴；否則 `HALT_REFUSED`、exit 78。
- `reopen`：新 JVM 開同一個世界。開服前先讀 crash 留下的 journal 檔 hash 與收據目錄清單（必須與 halt 當下相同），開服時載入 B／A 讀門格（磁碟狀態），參與者以 crash 基線存下的 playerdata 登入；之後等正式 owner 從磁碟續做到 checked 移除，核對事件序列、收據、檔案、兩側門格、資源與零移動，再把 B 門設為 CLOSED（模擬玩家之後自己關門）觀察 40 tick 不被舊旅程打開，正常停服寫 `final.json`。
- close 矩陣在 T5 之後仍以測試票保持 B（v1.6 C 不要求以 B 來源票重跑；B 無人無票由 `restart-close-unloaded-b` 的 B 收尾票見證）：兩個 phase 都以測試票保持 B 艙體外擴 4 格的 chunks（沿 Phase A 的 `holdChunks`）。例外是 T4B 的 `restart-close-unloaded-b`：reopen 不保持 B，由正式 B 收尾票載入（見「管理員說明：回程收尾的 B 收尾票（T4B）」）；其他列 B 一直由測試票保持；其中 restart／receipt 族的 7 列 reopen 另核每個收尾事件當下都沒有 B 收尾票（`noEntryTicket`、runner 的 `M7_HOME_REOPEN_B_TICKET`），close 矩陣 39 列的 phase 表（`M7HomeClosurePhases`）沒有改，不記這一欄。T5-5 的 corridor 族 10 列只在 crash 以測試票保持 A、B；reopen 不加測試票，B 由正式 B 來源票載入（見下方「corridor 族（T5-5）」）。T6-7a 的 transfer 族 7 列在 crash 以測試票保持 A、B；reopen 除 `ready-unreadable-late`（B 無人無票，由正式 B 收尾票 RESTART_VERIFY 載入）之外以測試票保持 B（見下方「transfer 族（T6-7a）」）。
- 注入點數量：每個注入點 `require=1`；沒有 ordinal 的注入點另加 `allow=1`（多出第二處呼叫時套用 mixin 就失敗）。`applyTarget` 與 `verify` 靠 ordinal 0／1 定位，假設 `HomeClosure.converge` 恰有 2 次 `applyTarget`、`HomeReceiptStore.publishOrVerify` 恰有 2 次 `verify`；改這兩個方法時要同步檢查注入點與事件序列。
- region 證據的範圍：新 JVM 在任何 tick 之前載入 B 門所在 chunk 讀門格（不是 raw MCA 解析），證明門格的磁碟內容。正式 checkpoint 呼叫的 relevant 集合只含 B、等於 `PassageTransferPolicy.homeChunks`；另以幾何獨立計算 B 門 25 格所在的 chunk（`setup.doorChunks`），斷言都在 relevant 集合內。`ChunkSaveCheckpoint.save` 實際是全伺服器存檔，A 的 dirty chunk 也會寫出；A 不變只以「A 門格各時點等於基線」證明，不宣稱 checkpoint 不寫 A。
- 路徑預算：Windows MAX_PATH 是 260（含結尾 NUL，可用 259 字元）。root 之下已知最長的子路徑是 B 世界的 entity region（`world/dimensions/quantumchamber/universe/<UUID>/overworld/entities/r.-1.-1.mca`，含開頭分隔字元 110 字元；B1 實測全長 240＝root 130＋110）。runner 啟動前對每一個選到的列計算 `run/m7-home-<runId>-<列名>` 的絕對路徑長度，加上預留 120 字元（region 座標變長與其他檔名）超過 259 就以 `M7_HOME_PATH_BUDGET` 拒絕，不在執行中途才撞到上限。新增列名或改用更深的 checkout 路徑時，以這條規則先檢查。
- 預期終局（群組）：A＝before-close（重開重新 mint ROOT_DISABLED，事件 13 個）；B＝after-close～before-publish（從已凍結 CLOSE 續做並發佈；checkpoint 之前的 cut 重開時 B 門仍是初始狀態、outcome APPLIED，之後 UNCHANGED；暫存檔保留）；C＝after-publish～before-remove（收據已存在只驗 exact、不覆寫，事件含 `verify-existing`）；D＝after-remove（什麼都不做、沒有 checkpoint）。細節見 SDD `t4b1-report.md` 的預期終局表；runner 的 `Assert-M7Crash`／`Assert-M7Reopen` 與 Java 各自核對同一張表。
- 兩種結束都核對：receipt 的 PID、StartTime（±1 秒）、startupNonce 與實際 JVM 相符、標示 testmod runtime；JVM 已結束；`world/session.lock` 可獨占開啟；latest.log 恰有一行 `M7_HOME_BEGIN`（reopen 另恰有一行 `M7_HOME_END`）。crash 另要求 Gradle 非 0、JVM 77、Gradle 輸出有 `finished with non-zero exit value 77`、沒有 `final.json`；reopen 要求 Gradle 與 JVM 都是 0、沒有 `halt.json`。
- latest.log 跨午夜（M7 T7-3 Step 0；使用者 2026-12-01「M7 T7、T8 收斂」裁示第 6 條）：上一點的 `M7_HOME_BEGIN`／`M7_HOME_END` 不再只讀 latest.log，改讀「本 phase 的當次日誌」。做法沿用 `gate-evidence.ps1`（`Get-GateLogSnapshot`、`Save-GateRuntimeLog`、`Read-GateRuntimeLog`）：phase 啟動前快照 `<root>/logs`，結束後把 latest.log 與 `<日期>-<序號>.log.gz` 複製到 `<phase>/runtime-logs/`，排除未變檔與前次內容（reopen 開服時 log4j 把 crash 的 latest 輪替成 `<日期>-1.log.gz`，內容與快照相同，不採用），其餘依 archive 日期、序號、最後 latest 串接（`<phase>/runtime-log.json`、`runtime-full.log`）。讀取失敗是 `M7_HOME_RUNTIME_LOG_READ`，行數不符是 `M7_HOME_RUNTIME_LOG_IDENTITY：BEGIN=… END=…`。`identity.status` 照 gates.ps1（兩個退出碼都是 0 才是 `EXIT_ZERO`），crash phase 的預期 halt 記為 `FAIL`、不要求非空，由 BEGIN 恰一行把關。`-VerifySummary`／`-VerifyAggregate` 的 `-SelfTest` 每次呼叫另跑一次合成 log 的跨日正例（BEGIN 在 phase 開始後輪替出的 `.log.gz`、END 在新 latest：必須 PASS，而且選到的是該 archive＋latest、開服輪替的前次 archive 標 `pre-run-content-rotated`；只讀 latest 必須失敗）與 3 個負控（前次 archive 不得採用、phase 前已存在的未變 archive 不得採用、輪替檔缺 BEGIN，都以 `M7_HOME_RUNTIME_LOG_IDENTITY` 被拒），計入 SelfTest 預算。`m6-universe-probe.ps1` 同法（見 M6 節）。
- 逾時沿 `probe-common.ps1`：`-IdleSeconds`（預設 90）、`-PhaseMinutes`（預設 5）、`-BlockMinutes`（預設 240）；逾時 FAIL、保留 root，不可同 root 重跑。啟動前已有非 daemon Java 就拒絕。
- summary `m7-home-run-<runId>.json`（`-EvidenceRoot`，預設 `.superpowers/verification`）記錄選擇（all／doorState／family／only；family 是 close、restart、receipt、corridor、transfer、entry、explore 或 explore-trip，corridor 自 T5-5 起、transfer 自 T6-7a 起、entry 自 T7-4 起、explore 自 M8 T13 起、explore-trip 自 M8 T14 起）、`selectedRows`、每列兩個 phase 的身分、退出碼、receipt 路徑與 SHA-256、耗時（每 phase、每列與總計）。`-VerifySummary` 唯讀逐列、逐 phase 重驗：列名與順序必須等於選擇的精確集合（不是只看總數）、phase 名稱恰為 crash／reopen、退出碼、receipt hash 與內容、JVM 與 root 不重用。`-SelfTest` 只改記憶體副本，負控為列缺少、多出、改名、對調、phase 改名、選擇不符、HEAD 不符，以及每列兩個 phase 的退出碼、receipt hash、crash 的 cut 與事件、reopen 的狀態與事件；每個負控都要以預期的具名錯因被拒，結束後再完整重驗原件。
- 完整性（T4 B2b-2，B1-M4、B2a-M5）：
  - summary 的 `treeClean` 不是 true（工作樹帶著未提交改動跑出）一律以 `M7_HOME_SAVED_TREE_DIRTY` 拒絕，不能歸到該 HEAD。
  - 單份 summary 只有「選擇 all、列恰為 `windows.native` 全部列（T4B 起 47 列，T5-5 起 57 列，T6-7a 起 64 列，T7-4 起 65 列，M8 T13 起 78 列，M8 T14 起 86 列）、treeClean=true」才輸出 `M7_HOME_VERIFIED_COMPLETE PASS`（T4 完整 PASS）。`-Only`、`-DoorState`、`-Family` 的 summary 驗過內容也只輸出 `M7_HOME_VERIFIED_SHARD PASS`（分片 PASS），兩個名稱不同，不能只看 exit 0；加 `-RequireComplete` 時分片以 `M7_HOME_NOT_COMPLETE` 失敗。
  - `-VerifyAggregate` 彙總多份分片：只接受 `-DoorState` 與 `-Family` 分片（`only`、`all` 以 `M7_HOME_AGGREGATE_SHARD` 拒絕）；至少兩份（`M7_HOME_AGGREGATE_INPUT`）；每份 treeClean（`M7_HOME_AGGREGATE_TREE`）、同一個 HEAD（`M7_HOME_AGGREGATE_HEAD`）、各自通過單份驗證（`M7_HOME_AGGREGATE_MEMBER`）；分片與列都不得重複（`M7_HOME_AGGREGATE_OVERLAP`）；列的聯集恰為 `windows.native`（`M7_HOME_AGGREGATE_UNION`）。合法組合只有「三個門態分片（13,13,13）＋restart＋receipt＋corridor＋transfer＋entry＋explore＋explore-trip」與「close＋restart＋receipt＋corridor＋transfer＋entry＋explore＋explore-trip」（M8 T14 起；M8 T13 起到 M8 T14 之前沒有 explore-trip；T7-4 起到 M8 T13 之前沒有 explore，T6-7a 起到 T7-4 之前沒有 entry，T5-5 起到 T6-7a 之前沒有 transfer，T5-5 之前也沒有 corridor），最後再明確比對（`M7_HOME_AGGREGATE_COMBINATION`）。PASS 輸出 `M7_HOME_AGGREGATE_COMPLETE PASS combination=doorState|family`，這也算 T4 完整 PASS。
  - `-SelfTest` 另補：每份 summary 加 `tree-dirty`；分片另加「選擇改成 all」（`M7_HOME_SAVED_SELECTION`）與「分片不能通過完整性判定」（`M7_HOME_NOT_COMPLETE`）；彙總另有缺片、重複成員、不同 HEAD、treeClean=false、成員自稱 all、only 成員、只給一份、列從一片搬到另一片（聯集不變但成員不符）8 個，並對每一份成員跑單份負控。T4B 之前的總數上限是 479（T4 B2b-2 派工簡報的讀法，不是使用者裁示）；46 列時為 376、406、426，T4B 起 47 列時為 384、414、434；T5-5 起 57 列時的總數見下方「57 列時的負控數」（516、576 已實測；556 未驗）；T6-7a 起 64 列時見下方「64 列時的負控數」（607、677 已實測；657 未驗）。
  - B 收尾票判定的負控（T5 Step 0；T4B 審查 M-5）：restart／receipt 族每一列（close 矩陣的 phase 表不記這兩欄）加「收尾後仍持票」（`end.entryTicketLease=true`，`M7_HOME_REOPEN_END`）；reopen 有事件的列另加「第一個收尾事件改成持票」（`M7_HOME_REOPEN_B_TICKET`；`receipt-player-closed` 沒有 reopen 事件）；`restart-close-unloaded-b` 另加「CLOSE 凍結之後的收尾事件沒有票」「該事件 B 有玩家」（都是 `M7_HOME_REOPEN_B_TICKET`）與「crash 當下持票」（`atHalt.entryTicketLease=true`，`M7_HOME_CRASH_STATE`）。47 列時 restart 族 11 個、receipt 族 7 個，合計 18 個。
  - corridor 族（T5-5，設計稿 7.7 與複審 N-4）不套上面這組 B 收尾票負控（族判斷由「不是 close」改成「restart 或 receipt」），改用自己的：
    - 每列 3 個：終局 B 來源票翻轉（`end.homeSourceTicket`，第 9 列預期持票、其他列預期已釋放，`M7_HOME_CORRIDOR_END`）、`bLoadedByFormalTicket=false`（`M7_HOME_CORRIDOR_B_TICKET`）、第一筆 trace 的世界改成 `minecraft:overworld`（`M7_HOME_CORRIDOR_NEVER_A`）。
    - 第 10 列 `corridor-measured-stopped` 另 2 個：第一個 close 事件的 `homeSourceTicket` 改成 true、`entryTicket` 改成 true，都是 `M7_HOME_CORRIDOR_B_TICKET`。
    - 合計 32 個（10×3＋2）。
  - SelfTest 預算（使用者 2026-11-19 11:5x 裁示「上限改 1000 個＋時限 120 秒（建議）」）：每一次 `-VerifySummary -SelfTest` 或 `-VerifyAggregate -SelfTest` 呼叫各自最多 1000 個負控，SelfTest 計時 120 秒（從第一個負控之前到最後的原件重驗之後）。第 1001 個負控在執行前以 `M7_HOME_SELFTEST_BUDGET` 拒絕。各負控完成後與原件重驗後核對耗時，超過以 `M7_HOME_SELFTEST_TIME` 失敗。現有預算負控各驗多一個、超時 0.1 秒的具名拒絕，恰在上限時仍接受。PASS 行在 `negativeChecks=` 之後記 `selfTestSeconds=`。M6 runner 與其他 gate 的時限不變。
  - 47 列時的負控數（T5 Step 0 實測，本機對 `run-all-b90f443e…` 的真實 summary 與由它切出的分片）：單份完整 404（2＋8＋8×47＋18），SelfTest 約 5.3 秒；family 三份彙總 434（2＋8＋10×3＋376＋18），約 5.8 秒；門態五份彙總 454（2＋8＋10×5＋376＋18），約 4.6 秒。單份分片：`-Family restart` 55、`-Family receipt` 51、`-DoorState` 116。每多一列原生 close 列多 8 個負控，restart／receipt 族另加該列的 B 收尾票負控。
  - 57 列時的負控數（T5-5）：
    - 單份分片已實測（`c6e26e1`；SDD `t5-5-chain-4a47f417.json`、`t5-5-focused-r3-4e34e4bf.json`、`t5-5-focused-r4-f6e1aae7.json`）：`-Family corridor` 124（2＋8＋2＋80＋32，SelfTest 約 0.6～0.7 秒）、`-Family restart` 55、`-Family receipt` 51（各約 0.3 秒）。CI 46173905988（`eedf2fc`）的分片實測相同：corridor 124、restart 55、receipt 51。
    - 公式與實測（`eedf2fc`）：單份完整 516（2＋8＋8×57＋18＋32；本機完整 run-all `run-all-a366fc3e…` 實測 `negativeChecks=516`，SelfTest 3.4 秒）；門態六份彙總 576（2＋8＋10×6＋456＋18＋32；CI 46173905988 的 aggregate 實測 `combination=doorState summaries=6 rows=57 phases=114 negativeChecks=576`，SelfTest 9.2 秒）；`-DoorState` 單份分片 116（同一 CI 的三個門態分片各 116）；family 四份彙總 556（2＋8＋10×4＋456＋18＋32）**未驗**：CI 只跑 doorState 組合，本機 run-all 不產生分片。
    - corridor 列每列 8＋3 個，第 10 列 8＋5 個。都在每次 1000 個、120 秒的上限之內。
  - transfer 族（T6-7a，T6 設計稿 9.4）不套 B 收尾票與 corridor 的負控，改用自己的族負控 P＝35：
    - 每列 4 個：終局 A 準備票翻轉（`end.rootTicket`，第 6 列預期持票、其他列預期已釋放，`M7_HOME_TRANSFER_END`）、crash 當下 Crossed 竄改（`atHalt.flushed.crossed` 空與非空互換，`M7_HOME_TRANSFER_CRASH_STATE`）、reopen 登入世界 A／B 翻轉（`loginPose.world`，`M7_HOME_TRANSFER_LOGIN`）、reopen `passage.ticks=0`（`M7_HOME_TRANSFER_PASSAGE_IDLE`）。
    - 列專屬 7 個：第 2 列 halt 時已存 playerdata（`atHalt.playerData.world` 改成 A，`M7_HOME_TRANSFER_CRASH_STATE`）；第 3 列 reopen 補傳事件（加一個 `move-before-crossed`，`M7_HOME_TRANSFER_REPLAY`）；第 4、5 列各「reopen 出現 READY」（`reopened=true`，`M7_HOME_TRANSFER_REOPENED`）；第 5 列 `start.expiredAtStart=false`（`M7_HOME_TRANSFER_EXPIRY`）；第 6 列 opened 早於重取（`ready.opened` 改成重取時間減 1，`M7_HOME_TRANSFER_TIMING`）；第 7 列觸發後出現 COLLAPSING（`window.collapsingSeen=true`，`M7_HOME_TRANSFER_REVIVED`）。
    - 合計 35 個（7×4＋7）；transfer 列每列 8＋4 個，另加該列的列專屬負控。
  - 64 列時的負控數（T6-7a；公式沿上方，P 是 transfer 族的族負控）：單份完整＝2＋8＋8×列數＋18＋32＋35；彙總＝2＋8＋10×份數＋8×列數＋18＋32＋35；單份分片＝2＋8＋2＋8×該族列數＋該族的族負控。
    - 公式與實測（`ef9f885`）：單份完整 607（2＋8＋512＋18＋32＋35；本機完整 run-all `run-all-dae1fcf8…` 實測 `negativeChecks=607`，SelfTest 3.7 秒，SDD `t6-7b-full-report.md`）；門態七份彙總 677（2＋8＋70＋512＋18＋32＋35，CI 跑這組；CI 46409488251 的 aggregate 實測 `combination=doorState summaries=7 rows=64 phases=128 negativeChecks=677`，SelfTest 9.7 秒；CI 46400986320（`65b999d`）也是 677，SelfTest 6.6 秒）；`-Family transfer` 單份分片 103（2＋8＋2＋56＋35；兩次 CI 的 transfer 片都是 103）；同一 CI 的其他分片：三個門態分片各 116、restart 55、receipt 51、corridor 124。family 五份彙總 657（2＋8＋50＋512＋18＋32＋35）**未驗**：CI 只跑 doorState 組合，本機 run-all 不產生分片。實測與推算相同。
    - 都在每次 1000 個、120 秒的上限之內。
  - 65 列時的負控數（T7-4；公式沿上方，另加 T7-3 Step 0 每次 SelfTest 呼叫的合成 log 負控 3 個與 entry 族的族負控 P_e＝14，見下方「entry 族（T7-4）」）：單份完整＝2＋3＋8＋8×列數＋18＋32＋35＋14；
    彙總＝2＋3＋8＋10×份數＋8×列數＋18＋32＋35＋14；單份分片＝2＋3＋8＋2＋8×該族列數＋該族的族負控。
    - 推算：單份完整 632（2＋3＋8＋520＋18＋32＋35＋14）；門態八份彙總 712（2＋3＋8＋80＋520＋18＋32＋35＋14，CI 跑這組）；`-Family entry` 單份分片 37（2＋3＋8＋2＋8＋14）；
      family 六份彙總 692。其他分片各多 3（restart 58、receipt 54、corridor 127、transfer 106、門態分片各 119）。實測見「entry 族（T7-4）」與 SDD `t7-4a-report.md`；完整 run-all 與 CI 的實測由 T7-4 B 段補。
  - 78 列時的負控數（M8 T13；公式沿上方，另加 explore 族的族負控 P_x＝17，見下方「explore 族（M8 T13）」）：單份完整＝2＋3＋8＋8×列數＋18＋32＋35＋14＋17；
    彙總＝2＋3＋8＋10×份數＋8×列數＋18＋32＋35＋14＋17；單份分片＝2＋3＋8＋2＋8×該族列數＋該族的族負控。
    - 推算：單份完整 753（2＋3＋8＋624＋18＋32＋35＋14＋17，run-all 跑這組）；門態九份彙總 843（2＋3＋8＋90＋624＋99＋17，CI 跑這組）；family 七份彙總 823；
      `-Family explore` 單份分片 136（2＋3＋8＋2＋104＋17）；其他分片不變（corridor 127、restart 58、receipt 54、transfer 106、entry 37、門態分片各 119）。M8 T13 實測與此相同（單份完整 753、explore 分片 136）。
  - 86 列時的負控數（M8 T14；另加 explore-trip 族的族負控 P_t＝9，見下方「explore-trip 族」）：單份完整＝2＋3＋8＋8×列數＋18＋32＋35＋14＋17＋9；彙總＝2＋3＋8＋10×份數＋8×列數＋99＋17＋9。
    - 推算：單份完整 826（2＋3＋8＋688＋18＋32＋35＋14＋17＋9，run-all 跑這組）；門態十份彙總 926（2＋3＋8＋100＋688＋99＋17＋9，CI 跑這組）；family 八份彙總 906；`-Family explore-trip` 單份分片 88（2＋3＋8＋2＋64＋9）；其他分片不變。
- run-all 與 CI 接線見下方「run-all 與 CI 接線（T4 B2b-3）」。

### B2a：其餘跨 JVM 鏈（`M7HomeChainPhases.java`）

manifest 在 close 矩陣 39 列之後再接 8 列（B2a 的 5 列、T4 P1 的 `receipt-mismatch-stop`、T4 P2 的 `receipt-write-fail-stop` 與 T4B 的 `restart-close-unloaded-b`），T5-5 起再接 corridor 族 10 列（見下方「corridor 族（T5-5）」），T6-7a 起再接 transfer 族 7 列（見下方「transfer 族（T6-7a）」），T7-4 起再接 entry 族 1 列（見下方「entry 族（T7-4）」），M8 T13 起再接 explore 族 13 列（見下方「explore 族（M8 T13）」），M8 T14 起最後再接 explore-trip 族 8 列（見下方「explore-trip 族」）；`m7-inventory.json` 的 `windows.native` 共 86 列（M8 T13 起到 M8 T14 之前是 78 列，T7-4 起到 M8 T13 之前是 65 列，T6-7a 起到 T7-4 之前是 64 列，T5-5 起到 T6-7a 之前是 57 列，T4B 起到 T5-5 之前是 47 列）、順序相同。選擇器 `-Family close|restart|receipt|corridor|transfer|entry|explore|explore-trip`，三個 `-DoorState` 分片（只含 close 列）與 restart（4 列）、receipt（4 列）、corridor（10 列）、transfer（7 列）、entry（1 列）、explore（13 列）、explore-trip（8 列）七族的聯集恰為全部列、互不重疊，runner 啟動時靜態核對（`13,13,13,4,4,10,7,1,13,8`；M8 T13 起到 M8 T14 之前是 `13,13,13,4,4,10,7,1,13`；T7-4 起到 M8 T13 之前是 `13,13,13,4,4,10,7,1`；T6-7a 起到 T7-4 之前是 `13,13,13,4,4,10,7`；T5-5 起到 T6-7a 之前是 `13,13,13,4,4,10`，T5-5 之前是 `13,13,13,4,4`）。fixture、receipt、halt 與 summary 沿 B1；預期終局與假設見 SDD `t4b2a-report.md`、`t4p1-report.md`、`t4p2-report.md`。列表改變時，舊 summary 的 `rowTable` 與新 manifest 不同，`-VerifySummary` 會以 `M7_HOME_SAVED_SUMMARY` 拒絕，要在新 HEAD 重跑。

| 列 | crash（halt 77 的點） | reopen 的預期 |
| --- | --- | --- |
| `restart-enable-before-entry` | HOME DORMANT；probe 持有同 SID 的 session operation guard 時以正式 `setEnabled(false)` 停用 A（根事件只排進記憶體佇列、回 false），guard 內原生 checkpoint 寫出 registry 的 disabled、journal 不重寫（`registry-saved`） | 開服掃描之前 direct `setEnabled(true)` 回 false；掃描後 stop 已 checked、時間是開服當下；正式 journal 入口的續行（MEASURED→COLLAPSING）被拒；第二次 enable（A 修復）成功；仍以 ROOT_DISABLED 收尾（13 事件） |
| `restart-ready-stop-crossed` | PASSAGE_READY、Crossed=[離線的第二位]、stop 已持久、A 已修復（`repaired-saved`） | ROOT_DISABLED（stop 優先於 RESTART_CLOSED）、Crossed 與通道時間保留 |
| `restart-ready-low-no-root` | 同上的 READY、沒有 stop；A 經正式供電協調由 POWERED 轉為 LOW（RETURNING），gamerule `spawnChunkRadius`=0，世界出生點移到 (-256,y,-256)（T4 B2b-2，`spawnSearchAvoidsA`）（`low-saved`） | 開服掃描不 latch；登入前再核出生搜尋碰不到 A、登入後 A 仍未載入（`aNotLoadedAfterLogin`）；RESTART_CLOSED（本 instance 的 startup UUID）；每個收尾事件當下 A 的 chunk 都未載入 |
| `restart-close-unloaded-b`（T4B） | 同上的 READY、部分 Crossed、沒有 stop，A 啟用（`ready-saved`） | 開服時 B 無人無票：不以測試票保持 B、不讀 B 門（`bNotLoadedAtStart`，start 的 B 門記 `NOT_LOADED`），參與者收尾之後才登入。正式回程終局 owner 以 RESTART_CLOSED（本 instance 的 startup UUID）凍結 CLOSE，之後取 B 收尾票（`HomeEntryTickets` CLOSE_CONVERGE，≤4 refs）載入 B 收尾；CLOSE 凍結的兩個事件當下沒有票，before-door 起每個交接事件當下都持有這份票、B 沒有玩家（`bClosedByTheEntryTicket`），收尾後票已釋放、A 解除 busy、Crossed 原樣保留 |
| `receipt-existing` | 收據已發佈、熱列移除的 journal flush 受控失敗（`remove-rejected`，RESTORED） | 從已凍結 CLOSE 續做、`verify-existing`、不覆寫（收據清單含修改時間不變）、before-remove 當下仍占用 |
| `receipt-player-closed` | 成功收尾後參與者以正式方塊互動關 B 門、原生 checkpoint（`player-closed`） | 沒有任何收尾事件、B 門保持 CLOSED/NONE（舊 SID 不掃收據） |
| `receipt-mismatch-stop`（T4 P1） | 同 `receipt-existing` 走到 `remove-rejected`（RESTORED，journal dirty）；同一個 tick 把收據換成同 SID、內容不同的合法收據，在 A、B 兩側控制器上方放海綿標記、把 gamerule `announceAdvancements` 設為 false，然後**正常停服**。halt 點 `stopped` 在 Fabric `SERVER_STOPPED`（`MinecraftServer.shutdown` 的最後；停服存檔丟出例外時不會走到）：只讀檔案核對 journal 已寫出、熱列與停服前相同、收據仍是竄改的那份、這個 SID 的管理員 ERROR 恰一則（`QUANTUMCHAMBER_COLLAPSE`），之後模擬管理員還原原本的收據，再 halt(77)。runner 的 crash 端核對另包含 `stoppingSeen`／`stoppedSeen` 與收據三個 hash | 開服時仍占用；停服前放的兩個標記與 gamerule 都已落盤；之後同 `receipt-existing`（從已凍結 CLOSE 續做、`verify-existing`、不覆寫） |
| `receipt-write-fail-stop`（T4 P2） | 同 `receipt-existing` 走到 `remove-rejected`（RESTORED，journal dirty）；同一個 tick 以 `M7NativeSaveFault` 武裝 journal 正式寫出的 atomic move 故障（`SessionJournalWindowFaultMixin` 的 `@ModifyArg` 把 `writePrepared` 的目標導向既存目錄；Windows 上是真正的 `AccessDeniedException`），先以 autosave 的同一條路徑 `saveAll(true,false,false)` 存一次（不得丟出、寫出失敗而保留 pending、journal 檔不變），放海綿標記、把 gamerule `announceAdvancements` 設為 false，然後**正常停服**：停服時的存檔先核對磁碟、重試寫出、再次失敗。halt 點 `stopped` 在 `SERVER_STOPPED` 之後：核對故障導向恰 2 次、journal 檔與停服前相同、記憶體仍 dirty 並保留 pending、收據不變、原生存檔的 ERROR（`QUANTUMCHAMBER_COLLAPSE_TICK`）恰一則、這個 SID 沒有收據 ERROR，解除故障後 halt(77) | 開服時仍占用；停服前放的兩個標記與 gamerule 都已落盤；之後同 `receipt-existing` |

- 每列 reopen 收尾後，參與者以正式方塊互動（`BlockState.onUse` → `QuantumBulkheadBlock.onUse`）關 B 門，40 tick 內不得有事件、checkpoint 或收據變動。
- runner 另核：crash／reopen 的事件序列與 outcome、各列 crash 當下的 journal／registry／收據／門狀態、開服掃描前的觀察（`early`）、收據的原因與 Evidence、收據檔案、checkpoint 範圍（含門 chunk）、移除前後的占用、零移動，以及每列必須成立的 Java 斷言名稱清單。`-SelfTest` 的逐列負控與 close 列相同（每列 8 個）；T5 Step 0 起本節的列另加上方「完整性」的 B 收尾票負控。corridor 族每列另 3 個、第 10 列另 5 個，見同一處。
- 同 JVM 的子項（`M7HomeClosureGameTests`）：`checkpoint_failure_keeps_close_and_lock`（checkpoint 結果未知）、`existing_receipt_mismatch_keeps_lock`（發佈前目標已存在而內容不同）、`published_receipt_mismatch_keeps_lock`（收據與熱列跨檔不符；T4 P1 起不再避開原生 autosave 的窗口，改成在不符而且 journal dirty 的期間正面呼叫 `saveAll(true,false,false)`（autosave 的同一條路徑）與 `saveAll(true,true,true)`（`/save-all flush`，原版 `SaveAllCommand` 的同一條路徑），斷言例外不傳出、raids 與 level.dat（flush 時另有兩側 chunk）都存到、journal 照原樣寫出、保鎖，管理員 ERROR 只記一次）；T4 P2 的 `native_save_write_failure_keeps_pending`（`M7NativeSaveFault` 讓 journal 正式寫出的 atomic move 失敗：checked 寫出與故障期間的兩次原生存檔都不得把例外傳出、journal 檔不變、保留 dirty／pending／待確認的 roll-forward、原生存檔的 ERROR 恰一則帶 `TICK_LOG_MARKER`；解除故障後由 recovery 的 journal 退避重試自行收斂）與 `native_save_skips_unhealthy_journal`（journal 不健康時原生存檔不丟出、不寫 journal，其他資料照常存到，恢復健康後照常寫出）。M4 recovery 的 `readback-fault` 自 T4 P2 起預期正常停服：原生 save 不丟出、不寫入、journal hash 不變，PENDING 類 ERROR 恰一則（訊息寫明需要重啟伺服器才能收斂），停服完成（SERVER_STOPPED、JVM exit 0）、磁碟上仍是那份 exact attempt；`recover`、`verify` 照舊。T4 B2b-1（P2-M4）起 `pending-stopped.json` 另記 `stopSaveCalls`（SERVER_STOPPING 之後真正進入 journal save 本體的次數，save HEAD 計數、被凍結取消的不算；ERROR 已去重，不能代替）與 `universeUnchanged`（與一般停服路徑相同，停服不得改 Universe catalog／world keys），Java 與 `m4-recovery-probe.ps1` 都要求 `stopSaveCalls≥1`、`universeUnchanged=true`。
- 共用 GT server 的殘留收尾（T4 B2b-1，P2-M3）：`M7HomeClosureGameTests.Projection` 記下 `settled()`／`dormant()` 建立的 SID，`close()` 時在釋放 B 區塊票之前，以正式路徑收掉仍在 journal 的列（必要時 checked 清租約、checked latch `ROOT_DISABLED`，再呼叫回程終局 owner 的 `HomeClosure.step`），成功記 `M7_GT_RESIDUE_CLOSED`，收不掉記 `M7_GT_LEFTOVER_HOME`（附 thresholds）；不在 test 結束後另等（下一個 batch 已開始）。`native_save_write_failure_keeps_pending` 因此先等 B 端就緒（`whenEntryReady`，最多 380 tick，tickLimit 2000→2300）。`M7CapacityFixture.admit` 先檢查共用 journal 沒有其他 HOME 列與 pending，不成立時以 `PRIOR_TEST_RESIDUE` 失敗，不誤報成容量問題。
- 原生存檔 ERROR 的去重（T4 B2b-1，P2-M2）：同一段失敗期間每一類只記一則；讀回確認的成功寫出結束這段期間，之後再發生同類失敗仍再記一則。收據 ERROR 的去重（SID×類別）在這個 SID 的收據核對（`verifyActive`）通過時清除（T4 B2b-2，B2b1-M2）：不符期間核對一直失敗，仍只記一則；修好之後同一個 SID 再犯會再記。不以「寫出成功」清除，因為未變動的不符列每次存檔都照原樣寫出成功。收據檔路徑由 `HomeReceiptStore.receiptPath` 單一來源計算，收據讀寫與這則 ERROR 共用（P2-M5 第 4 點）。
- `-VerifySummary` 的完整性檢查與 `-VerifyAggregate` 已在 T4 B2b-2 完成（見上方「完整性」）；run-all、CI 接線見下方「run-all 與 CI 接線（T4 B2b-3）」。

### corridor 族（T5-5：開服接手與走廊恢復，`M7HomeCorridorPhases.java`）

plan Task 5 :327 的切點以 Windows 原生跨 JVM 鏈驗證：crash 停在入場、選門、返還與清理的各個切點，reopen 以新 JVM 由正式的開服接手（attach）與返還引擎從磁碟續做。manifest 在上一節的 8 列之後接 10 列 `corridor-*`（`m7-inventory.json` 的 `windows.native` 同順序），以 `-Family corridor` 單獨選取。owned root、每列兩個 phase 各一個 JVM、halt／final receipt、summary 與驗證都沿 B1；runner 依族分派到 `Assert-M7CorridorCrash`／`Assert-M7CorridorReopen`。只放 Windows。

| 檔案 | 內容 |
| --- | --- |
| `src/testmod/java/dev/quantumchamber/gametest/M7HomeCorridorPhases.java` | 10 列的 phase 表、fixture、halt／final receipt 與斷言。`M7HomeClosurePhases.rows()` 接上它的 `NAMES`，`M7HomeProbe` 依列名分派 |
| `src/testmod/java/dev/quantumchamber/gametest/mixin/M7HomeCorridorWindowMixin.java` | cut 點，同一檔兩個 mixin 類：`M7HomeCorridorWindowMixin` 在 `SessionRecoveryState.save` 內 `JournalReadback.read` 之前（與 `SessionJournalWindowFaultMixin` 同一注入點）；`M7HomeCorridorCheckpointMixin` 在 `MeasuredWorldSaveCheckpoint.save(MinecraftServer, HomeSessionRecord)` 的 HEAD 與 RETURN（舊列的 overload 由 `MeasuredCheckpointFaultMixin` 注入，以完整 descriptor 區分）。每個注入點 `require=1`、`allow=1`，只通知，不改參數與結果，不吞例外 |
| `M7HomeProbe.java` 的 `corridorReached`／`Phase.corridor` | corridor 族的獨立事件通道；只有 corridor runner 覆寫，其他族不錄 |

- 共同 fixture（crash）：
  - A：蓋原艙，參與者帶 QuantumState 在艙內、未供電時以正式 `attemptArm` 登記（比照 close 列）。B：物化 COMPLETE 投影，B 門 CLOSED。之後 A、B 都以紅石塊供電，參與者移到 B 艙內（第 6、9 列兩人，其他列一人），A 艙內沒有人。crash 以測試票保持 A、B。
  - 基線 1：`ChunkSaveCheckpoint.save`（A、B 的相關 chunks）加 `saveAllPlayerData`（`baselineSaved`），之後以正式 `startHome` 入場。
  - 基線 2（第 2～10 列）：SUPERPOSITION 就緒之後，對走廊租約 chunks 與 B 做一次世界 checkpoint（`corridorBaselineSaved`），相當於一次 autosave；不存 playerdata（設計審查複審 N-2）。
  - 選門列（第 3～10 列）：參與者以原生移動走到 HOME 門前，以正式 `onUse` 點 current 實例的 HOME 門（`selectAccepted`）。

| # | 列 | 人數 | crash 切點 | cut 機制 | reopen 終局 |
| --- | --- | --- | --- | --- | --- |
| 1 | `corridor-arming` | 1 | ARMING 已 checked、還沒寫幾何，參與者在 B | `startHome` 回傳的同一個 callback 核過 checked ARMING（current＝flushed、沒有 pending；列是 RecordVersion 3、候選 ledger 是空的，`recordVersionThree`）就 halt | 轉 checked RETURNING（`convertedToReturning`）；參與者在 B 原地 Returned、不移動；清理、列移除、ack、B 來源票釋放、不 busy；A 的門與啟用狀態不變（`aDoorUnchanged`）。承接 M8 V10 的重啟子情境 |
| 2 | `corridor-superposition` | 1 | SUPERPOSITION 已 checked、mapping 已發布、基線 2 完成，參與者在走廊 | 同一個 END tick 做完基線 2、核過列是 RecordVersion 3（`recordVersionThree`）就 halt | 開服即登入，參與者在走廊被凍結 → RETURNING → 正式 B 來源票載入 B → 原生移回 exact B、Returned → 清理 → 列移除。另見證重建 space 的 HOME 門：清理開始前 `homeDoorAt` 回 present、`current=false`，`onUse` 回 FAIL、門不變（`restoredHomeDoorConsumed`）；入口門格回 empty（`entranceDoorNotHome`）。A 的門與啟用狀態不變（`aDoorUnchanged`）。承接 M8 V10 的重啟子情境 |
| 3 | `corridor-select-pending` | 1 | 點門已受理（SELECT_CHECK 票），MEASURED 還沒寫 | 同一個 END tick 內點門、核過就 halt | 同第 2 列；全程沒有選定（`noSelectionEver`） |
| 4 | `corridor-select-unconfirmed` | 1 | 選門的 MEASURED 已原子替換、strict 讀回之前：記憶體的 flushed 仍是 SUPERPOSITION，磁碟上已是 MEASURED | journal 讀回之前的通知；只在已點門、pending 是本 SID 選定的 MEASURED 時 halt | strict load 讀到 MEASURED（`selectionFromDisk`）→ 保留式返還 → DORMANT：選擇保留、租約空、B 來源票釋放、艙 busy |
| 5 | `corridor-measured` | 1 | MEASURED 已 checked、沒有人 Returned | 看到 checked 選門的第一個 END tick 就 halt | 同第 4 列的 DORMANT（`selectionKept`） |
| 6 | `corridor-partial-returned` | 2 | MEASURED；甲已 Returned、在 B，乙離線 | 看到 checked 選門的那個 tick 讓乙斷線；甲返還後 halt | 甲在 B 不動（`firstStayedInB`）；乙登入後回 exact B（`secondReturnedNextTick`）→ DORMANT |
| 7 | `corridor-cleanup-before` | 1 | 全員 Returned、走廊已在記憶體清空、HOME checkpoint 之前 | HOME checkpoint 的 HEAD（本 SID 的選定列） | 不移動任何人（`stayedInB`）；清理冪等、checkpoint → DORMANT |
| 8 | `corridor-cleanup-after` | 1 | 同上，HOME checkpoint 已完成、清租約的 roll-forward 之前 | HOME checkpoint 的 RETURN | 同上（`stayedInB`）；reopen 再 checkpoint 一次屬冪等 |
| 9 | `corridor-collapsing-partial` | 2 | 先到第 6 列的狀態，testmod 再以正式 journal 入口（guard 內的 `commitHomeRestore`）提交 MEASURED→COLLAPSING；甲 Returned、乙離線 | 同一個 END tick 確認 COLLAPSING 已 checked 就 halt | 甲在 B 不動（`firstStayedInB`）；乙回 exact B（`secondReturnedNextTick`）→ COLLAPSING 已清理：全員 Returned、租約空、B 來源票仍持有、艙 busy |
| 10 | `corridor-measured-stopped` | 1 | MEASURED、StopReason=ROOT_DISABLED 已 checked、registry 停用已落盤、沒有人 Returned | 看到 checked 選門的那個 tick 以正式 `setEnabled(false)` 停用 A，核 stop latch，再以 `ChunkSaveCheckpoint.save` 讓 registry 落盤後 halt | 返還 → DORMANT → 同一個 tick 先釋放 B 來源票（`sourceTicketReleasedBeforeClose`）→ 回程終局 owner 以 ROOT_DISABLED 收尾（close 的 13 個 cut 事件）、B 門 OPEN、收據、列移除 → 不 busy |

- 第 9 列的 MEASURED→COLLAPSING 是 testmod 造出的；production 的這條邊屬 T6。
- 事件錄製（設計稿 7.2）：
  - `journal-readback` 一律不錄，只當第 4 列的 cut。它的觸發次數隨 autosave 與各種 roll-forward 變動，錄了會偶發 FAIL。
  - `home-checkpoint-head`／`home-checkpoint-return` 只錄本 SID 的通知，選定與未選定都錄。
  - close／收據事件（`M7HomeCloseWindowMixin`、`M7HomeReceiptWindowMixin`）照名稱錄。
  - 每筆另記 `serverTick`、`gameTime`、`homeSourceTicket`（本 SID 的 B 來源票）、`entryTicket`（B 收尾票）、`bPlayers`（B 世界的玩家數）。
  - runner 只比對事件名稱序列。crash：第 7 列 `[head]`、第 8 列 `[head,return]`，其他列沒有事件。reopen：每列 `[head,return]`，第 10 列再接 close 的 13 個 cut（`before-close`…`after-remove`）。基線 1、2 直接呼叫 `ChunkSaveCheckpoint.save`，不經 HOME checkpoint，不產生事件。
- reopen：
  - 開服前讀到的 journal 檔 hash 必須等於 crash 當下（`journalBytesFromCrash`）。開服到登入之前，B 只用不建立的查詢，不加測試票。
  - SERVER_STARTED 時：走廊 space 已重建（`reservationRestoredAtStart`）、租約受保護（`corridorProtectedAtStart`）、還沒有 B 票（`noTicketBeforeLifecycle`）、B 的 home chunks 都還沒載入（`bNotLoadedAtStart`，只查詢、不載入；T5-5 fix1）、艙 busy（`busyAtStart`）、A 的 presence 是 BUSY（`aPresenceBusy`）。
  - 正式 B 來源票取在 B 世界的 Controller chunk、晚於開服（`bTicketFormal`）；B 全部載入時 B 沒有玩家（`bLoadedByFormalTicket`）。
  - 登入時機：第 2、3 列在 SERVER_STARTED 立即登入（參與者在走廊，見證 B 票取到之前就登入，結果仍只回 B）。其他列等到本 SID 的 B 來源票在、B 的 home chunks 全部載入、B 沒有玩家才登入。第 6、9 列的乙在甲登入 40 tick 之後才登入，Returned 在 JOIN 的下一個 tick 成立（`secondReturnedNextTick`，T5-5 fix1）。這個斷言證明不晚於 JOIN 的下一個 tick、也不在 JOIN 內同步返還；乙是在 END tick 的 AFTER phase 登入，同一個 tick 的 recovery 已經跑過，所以「JOIN 當 tick 不返還」由 in-process 的 `RETURNED_ON_JOIN_TICK` 見證（fix1 審查 M-1）。
  - 登入位置（`participantLoginPose`）是 crash 前最後一次存下的 playerdata（設計審查複審 N-1、N-2）：
    - 第 1 列：基線 1，在 B；
    - 第 6、9 列的甲與第 7、8 列：返還時的 checkpoint，在 B；
    - 第 6、9 列的乙：斷線時的存檔，在走廊；
    - 其他列：SUPERPOSITION 就緒當下的 pose，也就是 production 入場時存下的 checkpoint，在走廊。基線 2 不存 playerdata，所以入場 checkpoint 退化時這一項會失敗。
  - 參與者每個 tick 的世界都不是 `minecraft:overworld`（`neverInA`）；第一次返還移動時 `HomeRootFence` 已就緒（`fenceReadyAtFirstMove`）。第 1～9 列全程沒有 B 收尾票、A 票與 close 事件（`noEntryTicket`、`noRootTicket`、`noCloseEvents`）；第 10 列的每個 close 事件當下 B 來源票都已釋放（`sourceTicketReleasedBeforeClose`），也不取 B 收尾票、B 有玩家（`entryTicketNeverTaken`）。
  - 結束時租約範圍全是 AIR（`corridorClearedAtEnd`），之後靜止 40 tick（`quietKept`），正常停服寫 `final.json`。
- runner 另核：crash 當下 journal 的記憶體（current、flushed、pending）與磁碟 strict decode 依各列預期（`M7_HOME_CORRIDOR_CRASH`）；reopen 的事件序列、開服前 journal hash、B 來源票（`M7_HOME_CORRIDOR_B_TICKET`）、參與者從未在主世界（`M7_HOME_CORRIDOR_NEVER_A`）、各列終局（列移除、DORMANT 或 COLLAPSING 已清理，`M7_HOME_CORRIDOR_END`）與 Java 斷言名稱清單。`-SelfTest` 的負控見上方「完整性」。
- 開服接手對每個 HOME 狀態的決策另由 JUnit `M7HomeAttachActionTest`（5 案，`portable.junit`，M7 gate 的 `Main` 段）核對：「把選定的 MEASURED 轉 RETURNING」「沒有返還工作的列也取 B 票」這類變異在整合層有其他防線擋住，原生列可能看不出來，只有這一層能確定殺掉。
- 覆蓋界線：
  - corridor 列沒有涵蓋「走廊幾何已寫進世界、從未落盤就 crash」：第 2～10 列都先做基線 2 才 crash，第 1 列在寫幾何之前就 crash。
  - 磁碟上本來就是 RETURNING 的未選定列（例如取消之後、一人已返還時 crash）沒有原生列，只有 JUnit `M7HomeAttachActionTest.returningTakesTicketAndSpaceWithoutRewrite` 與讀碼支持。
- 耗時（本機實測，`c6e26e1` 的 focused r3／r4 與 `48b25db` 的 r1／r2）：每個 phase 約 17～19 秒、每列約 35～37 秒，`-Family corridor` 整族 355～358 秒；fix1 之後的兩輪（`7a9bf4d`、`eedf2fc`）整族 374／379 秒、單一 phase 最長 20.1 秒；完整 run-all `run-all-a366fc3e…`（`eedf2fc`）裡 10 列合計 353.7 秒（每列 33.6～37.1 秒）。每個 phase 都遠低於 `-PhaseMinutes 5`（設計稿 7.6 原估每列 50～75 秒、整族 9～12.5 分鐘，偏高）。run-all 與 CI 見下方「run-all 與 CI 接線（T4 B2b-3）」。
- `ci-rule-check.ps1` 的 M7 fixture 不在 run-all 內，由 SDD 驅動另外執行（設計稿第 10 節），見下方「M7 各段的最後重驗與 ci-rule-check fixture」。

### transfer 族（T6-7a：HomePassage 的跨越窗口、封存與續行，`M7HomeTransferPhases.java`）

plan Task 6 :361 的原生鏈與 :270 的「再操作 B」（T6 設計稿第 8、9 節；Q2 採 (b)：另加一列，不改 T4 testmod 的 `M7HomeChainPhases`；T4 testmod 只有 `M7HomeClosurePhases.rows()` 依設計稿授權加入 transfer 列）以 Windows 原生跨 JVM 鏈驗證。manifest 在 corridor 族之後接 7 列（列名就是 cut 名；`m7-inventory.json` 的 `windows.native` 同順序），以 `-Family transfer` 選取，CI 另成一片（`transfer`）。transfer runner 在 `start` 以 `M7HomeProbe.enableHomePassageAll` 讓 HomePassage 推進本 JVM 的全部 SID（crash 與 reopen 都是；其他族與 GameTest 照舊逐 SID 登記）。

| 列 | crash（halt 77 的點） | reopen 的預期 |
| --- | --- | --- |
| `move-before-crossed` | 正式入場（`startHome`→點 HOME 門→HomePassage live 提交 COLLAPSING→返還、清走廊→PREPARE→READY），參與者站到門口中線內側時做基線（世界 checkpoint＋playerdata，在 B），走到外側由正式跨越傳到 A；`commitCrossed` 的 HEAD（MOVED 之後、Crossed 寫入之前） | 依真檔登入在 B；Crossed 空；不補傳；`RESTART_CLOSED`、保原 timing；B 門 `OPEN/NONE` |
| `crossed-before-player-save` | 同上；`saveCrossedPlayerData` 的 HEAD（Crossed 已 checked、playerdata 仍是基線） | 登入仍在 B；Crossed 保留；不補傳、不拉回；`ALL_CROSSED` |
| `move-and-save` | 同上；`saveCrossedPlayerData` 的 RETURN（另讀磁碟上的 playerdata 必須就是此刻在 A 的 pose，排除存檔失敗也會到 RETURN 的情形） | 登入在 A、同 XYZ；Crossed 不回拉；`ALL_CROSSED` |
| `ready-unreadable-early` | 正式 journal 入口造 DORMANT，參與者由 A 原生移動進 B 艙（真 B 觸發）→PREPARE→READY，arm AUTHORITY_UNREADABLE（`M7HomeDoorGameTests.EntryAuthorityFault.armForProbe`）；`sealCommitted` 的 RETURN（reason＝AU、曾開膜、COMMITTED），原生 checkpoint | 開服即登入（B 已載入），開服核對 B 恢復 → `RESTART_CLOSED`、保原 timing／Crossed、不重開；磁碟上的 B 門已是 `CLOSED/NONE`（帶膜改關門那一支走不到） |
| `ready-unreadable-late` | 同上；checkpoint 之前把世界時間設到 expires＋1 | SERVER_STARTED 時 `getTime() ≥ expires`；B 無人無票，由正式 B 收尾票（RESTART_VERIFY）載入核對 → `RESTART_CLOSED`、不以 EXPIRED 重開；收尾之後參與者才登入 |
| `late-full-prepare` | 同上的 DORMANT 與觸發，延遲 FULL 擋第一張 A 準備票；租期 200 tick 逾時進 HOME_CHECK_WAIT（`enterCheckWait` 回 true 的 RETURN），原生 checkpoint（B 門仍是 PREPARE 的 sealed 量子膜） | 開服之後第一次觀察到 B 載入時量子膜交還一般開門（D10）之後參與者才登入；同 SID 重取票（沒有延遲）→ FULL → READY，opened 不早於重取、expires＝opened＋1200、沒有 StopReason；不收尾，正常停服之後 A 準備票歸零 |
| `b-reentry-after-enable` | 沿 `restart-enable-before-entry`：DORMANT、參與者在 B 艙內，持同 SID guard 以正式 `setEnabled(false)` 停用 A（根事件排隊、registry 落盤 disabled、stop 未落），halt | 掃描前 direct enable 回 false；掃描後 stop checked；參與者依真檔登入在 B 艙內、不移動：這個 SID 在開服集合內，開服之後第一次觀察到原參與者在艙內就是 B 端進入觸發，第 1 個 END tick 的 HomePassage 早於回程終局 owner 凍結 CLOSE（before-close 當下 HomePassage 已推進），列是「stop 已 latch、CloseIntent 仍是 NONE」；之後沒有 COLLAPSING、沒有 A 準備票、沒有 MEASURED→COLLAPSING 的提交嘗試或被拒的 WARN；第二次 enable 成功；`ROOT_DISABLED` 收尾，收據的 committedAt／opened／expires 仍是 −1（T6-7a fix1：取代設計稿 9.1 字面的「走出又走進」，controller 決定） |

- cut 點與錄製事件在 `mixin.M7HomeTransferWindowMixin`（目標 `HomePassage`，與 T6-2 的 opt-in 鉤子同一類，mixins.json 不變）：`move-before-crossed`、`crossed-before-player-save`、`move-and-save`、`sealed-unreadable`、`check-wait` 是 cut；`root-ticket-acquired`（`acquired`）、`ready-committed`（`commitReady`，只錄 checked 列已是 READY 的那一次）、`crossed`（`commitCrossed` 回傳非 null）、`entry-stopped`、`root-event` 只錄。只錄本 SID；crash phase 走到本列的 cut 寫 `halt.json` 後 halt，reopen 只錄。每個注入點 `require=1`，單一回傳點的另加 `allow=1`。
- 事件序列：crash 依列是 `root-ticket-acquired, ready-committed` 加 cut（第 1～3 列 cut 之前另有同一 tick 的 `move-before-crossed`、`crossed-before-player-save`）；第 6 列是 `root-ticket-acquired, check-wait`；第 7 列沒有事件。reopen 第 6 列是 `root-ticket-acquired, ready-committed`，其他列是回程終局 owner 的 close 13 cut。
- runner（`Assert-M7TransferCrash`／`Assert-M7TransferReopen`）另核：cut 當下 checked 列（current＝flushed、沒有待寫出）、Crossed、磁碟上的 playerdata 等於預期登入位置、各列狀態（READY／SEALED(AU)／COLLAPSING／MEASURED、A 準備票、B 門、registry）；reopen 沒有跨越事件也不換世界（`M7_HOME_TRANSFER_REPLAY`）、依真檔登入（`M7_HOME_TRANSFER_LOGIN`）、HomePassage 推進數大於 0（`M7_HOME_TRANSFER_PASSAGE_IDLE`）、終局與停服之後的 A 準備票（`M7_HOME_TRANSFER_END`；方案 #19：SERVER_STOPPING 的預設 phase 之後 lease 與 refs 都歸零）、收尾原因與證據（`M7_HOME_TRANSFER_CLOSE`）、Crossed 與 timing（`M7_HOME_TRANSFER_CROSSED`）、第 4、5 列不重開（`M7_HOME_TRANSFER_REOPENED`）、第 5 列期限已過（`M7_HOME_TRANSFER_EXPIRY`）與 CLOSE 凍結當下已持 B 收尾票（`M7_HOME_TRANSFER_RESTART_VERIFY`，fix1）、第 6 列 opened 與 expires（`M7_HOME_TRANSFER_TIMING`）、第 7 列窗口（`M7_HOME_TRANSFER_REVIVED`），以及每列必須成立的 Java 斷言名稱清單。
- reopen 另以 `LogCapture` 擷取 `quantumchamber` logger（沿 T6-6 GameTest 的見證）：HomePassage 對本 SID 的推進丟出例外（`passageStepsClean`）在每一列都不得出現；第 4、5 列另不得有 SEALED(AUTHORITY_UNREADABLE) 的重試（`noReopen`）；第 7 列另不得有 MEASURED→COLLAPSING 的提交嘗試或被拒（`noCollapsingAfterTrigger`）。資料層會拒絕帶通道時間的 COLLAPSING 與帶 stop 的 restore，所以「曾開膜也重試」「有 stop 仍續行」的錯誤只會留下 WARN，不會改 journal。
- 族 RED 的殺手（T6-7a 與 fix1）：「開服重開 READY」只由第 1 列殺（第 2、3 列全員已跨越，`passage()` 在套 passable 與取票之前就 return，看不到）；「AU 開服後對曾 READY 的列 restore」只由第 4 列殺（第 5 列收尾之後才登入，重試的進入觸發在收尾之前不會成立，第 5 列的 `noReopen` 只是防線、不是殺手）；「DORMANT 觸發無視 stop」（拿掉 `HomePassage.advance` 開頭的 StopReason 交出）由第 7 列殺；T4 rm1 由第 7 列的 `scanLatchedStop` 殺。
- 覆蓋界線：第 4、5 列的 cut 在 `sealCommitted` 的 RETURN，同一步已套上進入 SEALED 的關門，所以 T6-6 的「開服之後 SEALED 帶膜改關門」走不到（磁碟上已是關門，第 4 列斷言之）；第 6 列結束時列仍是 READY（不收尾），A 準備票的釋放由停服見證。
- 耗時（本機實測，`65b999d` 的兩輪 `-Family transfer`）：每列 33.2～40.3 秒（`late-full-prepare` 最長，crash 要等 200 tick 的租期逾時），整族 247.5／250.2 秒，單一 phase 最長 24.8 秒；T6 設計稿 9.5 原估每列 40～65 秒、整族 330～400 秒（偏高）。CI 秒數以 corridor 片的 CI／本機比值（3.36～3.40）外推約 832～851 秒；CI 實測（執行 step 的起訖時間差）：46400986320（`65b999d`）538 秒、46409488251（`ef9f885`）709 秒，都低於外推。完整 run-all `run-all-dae1fcf8…`（`ef9f885`）裡 7 列合計 246.7 秒（每列 33.4～39.8 秒）。
- 路徑預算：最長的列名 `crossed-before-player-save`（26 字元）比 `corridor-collapsing-partial`（27）短，原本 checkout 的路徑夠用；放在 checkout 之下 `.superpowers/` 的拋棄式 clone，root 前綴長了 15 字元以上，會被 `M7_HOME_PATH_BUDGET` 擋下這一列（corridor 族的長列名同理）。

### entry 族（T7-4：正式 A 旅程與正式回程，`M7HomeEntryPhases.java`）

plan :389 的原生部分（T7 設計稿 10.1 第 1 列；使用者 2026-12-01「M7 T7、T8 收斂」裁示第 2 條：一條正例鏈為上限、不做切點矩陣）以 Windows 原生跨 JVM 鏈驗證，同時是 plan :385「startup recovery、stop」的真重啟見證。manifest 在 transfer 族之後接 1 列 `formal-home-trip`（`m7-inventory.json` 的 `windows.native` 同順序），以 `-Family entry` 選取；CI 併入既有 `restart-receipt` 片（`values: restart,receipt,entry`，job、step 都不新增）。runner 在 `start`（mod 初始化，`SERVER_STARTING` 與第一個 server tick 之前）以 `M7HomeProbe.enableEntryAll` 開放本 JVM 全部 B 的協調器 B 分支與 HomePassage（crash 與 reopen 都是；GameTest 照舊依 B 端點登記）。

- crash：fresh 世界蓋 A（M5 collapse probe 的原艙寫法、正式 `attemptArm` 登記），兩位參與者 P1、P2 帶 QuantumState 在 A 艙內。**正式 A 旅程**（不是 fixture 產 B）：P1 親手開 A 門 → A 供電（門開著不出發）→ 下一個 tick 親手關 A 門（協調器出發）→ 走廊 358 扇側門 → P1 以原生互動點一扇 NEW 候選門 → 塌縮、兩人返還 A、RESOLVE（U 物化）→ PREPARE（投影寫入 U）→ PASSAGE_READY → 兩人越過 A 門板中線到 U（M5 的「(b) 全員都已跨過」收尾）。B＝U 的投影：PROJECTION、沒有 chamber UUID、投影端點 VALID。兩人以原生移動進 B 艙、B 供電（測試票保持 B），P2 親手關 B 門 → 真實協調器同步出發（checked ARMING、B 7；M8 T6 起不檢查 A）→ 走廊（唯一 HOME 門）→ P1 真互動點門 → COLLAPSING、返還 exact B → PREPARE → READY（B 15、passable 量子膜）→ P1 越過 B 門板中線到 A 同 XYZ（到達 title）→ P2 在 B 艙內親手關 B 門（PARTICIPANT_CLOSED）→ 回程終局 owner 的 13 個 cut，在既有 cut `after-remove`（`M7HomeCloseWindowMixin` 經 `M7HomeProbe.reached`）寫 `halt.json`、`Runtime.halt(77)`。halt 之前核 T7-3 規格席 D-1 (c)（不成立就 HALT_REFUSED、78）：列已 checked 移除、收據 PARTICIPANT_CLOSED 而 Crossed 只有 P1、B latch、P2 在 B 艙內剩餘藥效 > 100000 tick、B 門 CLOSED、B 有電、P1 在 A，兩人的 playerdata（reopen 的預期登入位置）與 A 艙體（7×7×7，READY 時與 halt 時相同）。
- reopen：開服之前（mod 初始化）讀 crash 的原件與 B Controller 已存 NBT 的 latch（raw MCA，`M5CollapseDiskEvidence.blockEntityBoolean`）；`order` 記 `enableEntryAll`、`SERVER_STARTING`、`SERVER_STARTED`、第一個 END tick 與第一次 B 分支評估（`refreshEntry`）的序號與當下 SSM 是否已 attach。P2、P1 依真檔登入：P2 在 B 艙內、藥效未到期、B 門 CLOSED、B 有電、B latch（具名 `reopenPrecondition`，否則窗口會空真）；P1 在 A 同 XYZ；收據 exact；A 艙體與 READY 時相同。B 開始 block ticking 之後的窗口至少 100 tick、B 的協調器評估至少 3 次：每 tick 沒有暫占、沒有這座艙的列（`NEW_SID_WITHOUT_RECLOSE`），結束時 B 3。之後 P2 親手開、關一次 B 門 → 2 tick 內以新 SID 出發（checked ARMING、B 7、latch 解除）→ 正常停服（`final.json`）。
- runner（`m7-home-probe.ps1`）依族分派到 `Assert-M7EntryCrash`／`Assert-M7EntryReopen`：crash 的事件序列恰為 13 個 cut、A 旅程的身分（A 的 SID 與回程不同、U、B 的世界）、halt 當下的狀態（`M7_HOME_ENTRY_A_TRIP`、`M7_HOME_ENTRY_CRASH_STATE`）；reopen 沒有收尾事件、磁碟 latch（`M7_HOME_ENTRY_LATCH`）、`enableEntryAll` 早於 `SERVER_STARTING`、第一次評估與第一個 END tick（`M7_HOME_ENTRY_ENABLE_ORDER`）、第一次評估時 SSM 已 attach（`M7_HOME_ENTRY_ATTACH`）、窗口（`M7_HOME_ENTRY_WINDOW`）、新 SID（`M7_HOME_ENTRY_RECLOSE`）、依真檔登入（`M7_HOME_ENTRY_LOGIN`）、開服前提（`M7_HOME_ENTRY_PRECONDITION`）、A 艙體（`M7_HOME_ENTRY_A_CHANGED`）、收據檔（`M7_HOME_ENTRY_RECEIPT`），以及兩個 phase 的 Java 斷言（`crashObserved`／`reopenObserved`）。
- 族負控 P_e＝14：crash 4 個（`atHalt.bDoor` 改成 OPEN、`atHalt.p2InB=false`、收尾原因改成 ALL_CROSSED，都是 `M7_HOME_ENTRY_CRASH_STATE`；A 旅程的 SID 改成回程的 SID，`M7_HOME_ENTRY_A_TRIP`），reopen 10 個（磁碟 latch 改 false、第一次評估改成未 attach、`enableEntryAll` 的序號改到第一次評估之後、窗口評估 2 次、窗口 99 tick、新 SID 改成舊 SID、P1 的登入世界改成 B、開服時 B 門 OPEN、A 艙體 SHA 改掉、收尾後收據檔清單清空，依序是 `M7_HOME_ENTRY_{LATCH,ATTACH,ENABLE_ORDER,WINDOW,WINDOW,RECLOSE,LOGIN,PRECONDITION,A_CHANGED,RECEIPT}`）。entry 列每列 8＋14 個。
- 耗時與路徑預算：列名 `formal-home-trip` 16 字元，在路徑預算之內。本機實測與 restart-receipt 片的 CI 推算見 SDD `t7-4a-report.md`；CI 實測由 T7-4 B 段補。

### explore 族（M8 T13：從投影艙出發的一般門旅程的跨 JVM 狀態窗口，`M7ExplorePhases.java`）

M8 spec V16 的狀態窗口（plan Task 13；移動與結案窗口是 T14 的 explore-trip 族），設計見 M8 SDD `t13/design.md`。manifest 在 entry 族之後再接 13 列，列名是 `explore-<cut>`，都不超過 27 字元。

| 列 | crash（halt 77 的點） | reopen 的終局 |
| --- | --- | --- |
| `explore-select-moved` | 正式出發，P1 點 NEW 門：正式檔已原子替換、讀回失敗（pending 保留、磁碟就是這次的選擇）；pending 期間 P2 點另一扇被拒（REJECTED） | strict 載入磁碟上的選擇，兩人回 exact B，開服集合的 DORMANT 第一次觀察就提交 COLLAPSING（目的地＝那次選擇） |
| `explore-select-moved-saved` | 同上，之後原生存檔判出 `JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED`、之後的 checked 提交與存檔都不寫出 | 同上 |
| `explore-home-select-pending` | 正式出發，P1 點 HOME 門受理（票未 FULL 時 P2、P1 點一般門分別看到「已有人在選回家門」「正在檢查原艙…」，journal 沒寫）；SELECT_CHECK 票 FULL 後 HOME 選擇邊（RecordVersion 2、TravelCapabilityVersion 1、沒有 Explore、`Home.Selection`＝HOME）已原子替換、讀回失敗（pending 保留，P1 收到 `m7.select_failed`）；pending 期間 P2 點一般門被拒（REJECTED） | strict 載入磁碟上的 RecordVersion 2 HOME 列，照 M7 續行：兩人回 exact B，提交 HOME 的 COLLAPSING（列與磁碟仍是 RecordVersion 2、沒有 Explore） |
| `explore-selected-returning` | P1 點 NEW 門選定，P2 同一個 tick 斷線；HomePassage live 提交 COLLAPSING、P1 回 B，halt | 取 B 票、重建 space，P2 登入後回 exact B，清租約，COLLAPSING 保留原目的地 |
| `explore-selected-dormant` | fixture：已選 NEW 的 DORMANT，參與者在 B 艙外 | 參與者在艙外 40 tick 不提交；送進 B 就提交 COLLAPSING |
| `explore-source-after-door` | fixture：COLLAPSING(SOURCE)。主案：收尾改門、B checkpoint 之後，移除列的寫出被導向而失敗（在 M5 窗口 `DESTINATION_CHECKPOINT` 內武裝 `M7NativeSaveFault`，事件 `source-remove-fault`），磁碟上門已開、列還在。備案：改門之後、checkpoint 之前 | 參與者不登入、B 由正式 B 來源票載入（主案開服時 B 門已是一般開門，備案是關門）後斷電，才開放 HomePassage：checkpoint 恰一次、移除（主案重做期間門不再改）；沒有收據、沒有 latch，四份權威檔不變 |
| `explore-after-materialize` | fixture：COLLAPSING(NEW)，參與者在艙外；RESOLVE 的 discovery 追加確認（M5 窗口 `DISCOVERY_APPENDED`） | RESOLVE 不重複（discovery、catalog 各一筆），參與者進艙後 PREPARE → READY、投影 COMPLETE |
| `explore-before-complete` | fixture：COLLAPSING(NEW)，參與者在艙內；投影 PENDING、方塊已寫，目的世界 checkpoint 之前 | PENDING 照第一次寫入重做（INFO 的投影＝FIRST_WRITE 恰一則）→ COMPLETE → READY |
| `explore-ready-restart` | fixture：PASSAGE_READY（目的地不物化），B 門套上 passable 膜之後存檔 | RESTART_CLOSED 收尾（13 個 cut），收據的列是 RecordVersion 3，B 的 latch 為真（spec 5.4） |
| `explore-ready-unreadable` | fixture：PASSAGE_READY，當站權威讀不到 → SEALED(AUTHORITY_UNREADABLE)（`sealed-unreadable` cut） | 權威恢復，RESTART_CLOSED 收尾，曾開通道的不重開，B 的 latch 為真 |
| `explore-dead-root-selected` | fixture：A 先斷電，再以正式維護入口拆除並落盤（`ChamberLifecycleService.dismantleOrigin`；旅程期間 [R3] 拒絕拆除，所以排在造列之前），之後造已選 NEW 的 DORMANT | 開服 fence 不碰一般門列（沒有 StopReason），參與者進艙後照常走到 READY |
| `explore-unreadable-invalid` | fixture：COLLAPSING(NEW)，參與者在 B 艙外；同一個 tick 直接寫成 SEALED(AUTHORITY_UNREADABLE)，從沒開過通道、沒有 RESOLVE | 開服時當站的投影紀錄在記憶體裡錯配（檔案不動）；參與者在艙外 40 tick 不重試，進 B 艙後重試恰一次（不要求權威 VALID）→ 準備時改封永久 SEALED(ENTRY_AUTHORITY_INVALID)，管理員 ERROR 恰一則、C 沒有這座艙的投影紀錄；之後 A 停用、斷電即可解除（不真的拆），封存的列不變 |
| `explore-old-unselected` | V17 (c) 的原生替代（D5(ii)）：正式出發之後以正式取消收掉，記下租約與參與者；同一座艙以正式 journal 入口造 M7 格式（8 參數建構子，RecordVersion 2、沒有 Explore）的未選定 SUPERPOSITION，參與者回到走廊原位 | strict 載入 M7 列 → 開服接手轉 RETURNING → B 來源票載入 B 之後參與者登入、返還到 exact B、不經過 A → 列移除、靜止 40 tick；期間列一直是 RecordVersion 2、沒有收據 |

第 6 列目前採主案（`M7ExplorePhases.SOURCE_CUT_AFTER_CHECKPOINT=true`，runner 的 `$exploreSourceAfterCheckpoint` 同值）；T13 實測主案第一次就通過（crash／reopen 都 PASS），所以維持 true；日後改成備案時兩處要一起改成 false。

- cut 點都用既有通知點，不新增 mixin：`M7HomeCorridorWindowMixin` 的讀回通知（T5-5 起只當 `corridor-select-unconfirmed` 的 cut；M8 T13 起另作受控故障點：第 1～3 列由 runner 在通知裡丟受控例外，mixin 不吞例外，`SessionRecoveryState.save` 把它當讀回失敗、保留 pending；mixin 檔依 plan 不改）、M5 的 crash 窗口（`M5TestHooks.CRASH_POINT`，第 6、7、8 列）、`M7HomeTransferWindowMixin` 的 `ready-committed`、`sealed-unreadable`，以及回程終局 owner 的 13 個 cut。第 6 列主案另在 checkpoint 窗口內武裝既有的 GameTest 工具 `M7NativeSaveFault`。
- 第 3 列與 corridor 族的 `corridor-select-unconfirmed` 不同：那一列在 HOME 選擇的讀回之前 halt，磁碟已是 MEASURED，reopen 走保留式返還到 DORMANT；這一列讓讀回失敗、server 繼續跑（P1 收到選門失敗、P2 被拒）之後才 halt，驗的是 M8 build 寫出的 HOME 選擇邊仍是 M7 格式（RecordVersion 2、沒有 Explore），reopen 照 M7 續行到 COLLAPSING。
- HomePassage 以 `enableHomePassageAll` 推進本 JVM 的全部 SID；第 6 列 reopen 等 B 斷電之後才以 `enableHomePassage(sid)` 開放。
- 第 12 列的錯配：reopen 在 SERVER_STARTED 改記憶體裡已確認的投影 ledger（沿 `M7ExploreFixture.mismatchStation`，以反射換 `CollapseAuthorities` 的 slot；檔案不動，投影 ledger 不是 PersistentState，autosave 不寫）。驗的是 M8 spec D-33 的真重啟：開服集合裡從沒開過通道的 SEALED(AUTHORITY_UNREADABLE)，重試不要求權威 VALID，持續失效由準備改封永久。
- runner 依族分派到 `Assert-M7ExploreCrash`／`Assert-M7ExploreReopen`：crash 的事件序列、halt 當下的列（記憶體三份與磁碟 raw 列）依各列預期（`M7_HOME_EXPLORE_CRASH`）；reopen 的事件序列、開服前 journal hash、終局種類（`M7_HOME_EXPLORE_END`）、各列的見證（`M7_HOME_EXPLORE_REOPEN`）與 Java 斷言名稱清單。錯誤訊息與收據只讀一定存在的欄位（StrictMode 下列或收據不存在時只有 `present`）。
- 族負控 P_x＝17：每種終局各 1 個（該份 summary 第一個 COLLAPSING、READY、REMOVED、SEALED 列的 `end.kind` 換成別的種類），列專屬 13 個（磁碟列不是那次嘗試、`restartRequired` 為假、HOME 選擇邊的磁碟列是 RecordVersion 3、crash 時兩人都已返還、艙外就提交、重做時 B 仍有電、discovery 兩筆、開服時投影已 COMPLETE、收據的列是 RecordVersion 2、曾 READY 的重開、A 的 registry 紀錄還在、crash 時的封存列開過通道、M7 列的磁碟列是 RecordVersion 3）。
- CI：explore 族併入 `corridor` 片（`values: corridor,explore`；使用者 2026-12-07 Q3「併入既有分片（建議）」），彙總 `combination=doorState summaries=9 rows=78 phases=156`；run-all 的常數 78／156（M8 T14 起分別是 summaries=10 rows=86 phases=172、86／172，見「explore-trip 族」）。
- V17：GameTest `M7ExploreDepartureGameTests.m7_rows_finish_with_original_meaning_under_m8`（`Entry` 段多 1 案；M7 列已選 HOME → M7 續行，A 停用 → M7 以 ROOT_DISABLED 收尾，收據的列是 RecordVersion 2）；JUnit `M7HomeAttachActionTest#generalSelectedRowAttachesTicketAndSpace`（`Main` 的 JUnit 多 1 案；開服接手以 `selected()` 判斷已選一般門的列）。Windows 的 GameTest 多 1；`portable.junit` 多 1，兩個平台都計（Ubuntu 的 JUnit 也多 1）。V17 的「RecordVersion 3 的 journal 被只認 RecordVersion 2 的 decoder 拒絕」是既有的 JUnit `M7ExploreRecordTest#m7DecoderRejectsRecordVersionThree`（M8 T2）。「M7 列未選定 → 回 B」（V17 (c)）的 GameTest 做不出來（journal 的提交邊不允許未選定的列拿掉 Explore；以 journal 入口直接造的 M7 列沒有 runtime，當站斷電不會轉 RETURNING），依使用者 2026-12-09 的裁示（controller 的讀法，見 M8 note 的 T12A 結案節）改成原生列 `explore-old-unselected`（見上表）。舊候選列（V17 (d)）沒有試做 GameTest，交 V20 的既有案（controller 接受的偏離，M8 T13 審查 M-1）：M5 GameTest `M5CollapseGameTests#nether_side_doors_are_refused_and_an_m4_source_receipt_still_completes_windows`（M4 時期的 SOURCE 收據照 M5 收尾）、`#native_source_selection_collapses_returns_the_cohort_and_opens_the_door_windows`、`#dormant_source_receipt_resumes_only_on_a_powered_enabled_entry_edge`，以及 M5 跨 JVM 鏈 `w10`（M4 時期的 Nether／End 收據）、`w11`（M4 時期的存檔第一次以 M5 開啟），都在每次完整回歸以 M8 build 執行；三個 M5 GameTest 另在 CI 的 M5 GameTest 必跑，`w10`、`w11` 只在完整回歸。M8 的 `HomePassage`、`HomeClosure` 不碰舊候選列由型別保證，沒有明確斷言。
- 第 1～3 列的讀回故障是 runner 自己丟的受控例外（字句「M8_T13 受控：journal 讀回失敗（atomic move 已完成）」），不是真的 AccessDenied，不計入 AccessDenied 的重跑額度。

### explore-trip 族（M8 T14：B→C 的移動存檔窗口、一般門列的 CLOSE 縫隙與 V11 的正式 A→B→C→A，`M7ExploreTripPhases.java`）

manifest 在 explore 族之後再接 8 列：`explore-move-before-crossed`、`explore-crossed-before-save`、`explore-move-and-save`、`explore-close-before-close`、`explore-close-after-door`、
`explore-close-after-publish`、`explore-close-after-remove`、`formal-continuous-trip`。設計見 M8 SDD `t14/design.md`。cut 點只讀使用 `M7HomeTransferWindowMixin`（跨越的三個存檔窗口）、
`M7HomeCloseWindowMixin` 與 `M7HomeReceiptWindowMixin`（結案的 13 個 cut）。族負控 P_t＝9（終局只有 REMOVED 一種，1 個；每列 1 個列專屬）。CI：併入 `restart-receipt` 片
（`values: restart,receipt,entry,explore-trip`），彙總 `combination=doorState summaries=10 rows=86 phases=172`；run-all 的常數 86／172。

| 列 | crash 的 halt 點 | halt 當下 | reopen 的收尾與事件 | 登入與終局的世界 |
|---|---|---|---|---|
| `explore-move-before-crossed` | `commitCrossed` HEAD（`move-before-crossed`） | READY、crossed 空、P1 已原生移到 C、playerdata 仍在 B | RESTART_CLOSED，13 個 cut | B |
| `explore-crossed-before-save` | `saveCrossedPlayerData` HEAD | crossed＝[P1]、P1 在 C、playerdata 仍在 B | ALL_CROSSED，13 個 cut | B |
| `explore-move-and-save` | `saveCrossedPlayerData` RETURN | crossed＝[P1]、playerdata 在 C | ALL_CROSSED，13 個 cut | C |
| `explore-close-before-close` | `before-close` | 沒有 CloseIntent、沒有收據、B 沒有 latch | ALL_CROSSED，13 個 cut | C |
| `explore-close-after-door` | `after-door` | CLOSE(ALL_CROSSED)、B 門一般開門、還沒有收據 | 續做 `before-door` 起 11 個 cut | C |
| `explore-close-after-publish` | `after-publish` | 收據已發佈（RecordVersion 3、一筆 ledger）、列還在 | 續做 8 個事件（含 `verify-existing`），收據 bytes 不變 | C |
| `explore-close-after-remove` | `after-remove` | 列已移除、收據在、B latch | 沒有事件；B latch 讀自磁碟 | C |
| `formal-continuous-trip` | HOME 列的 `after-remove`（全程正式操作 A→B→C→A） | P1 在 A 同 XYZ、HOME 收據 RecordVersion 2、B 與 C 都 latch | 沒有事件；C latch 讀自磁碟；P1 在 A 不出發、沒有新 SID（靜止見證） | A |

收尾原因（讀碼 `HomeClosure.decide`，T14 實測相同）：第 1 列在 Crossed 寫入之前 crash，開服時是 RESTART_CLOSED；第 2～7 列開服時全員已跨越，是 ALL_CROSSED。一般門列的
收尾不分原因，都在改 B 門之前上 B latch（`HomeClosure.converge`）。

### 管理員說明：M7 build 不能開有 M8 列的存檔（M8 spec 7.2）

M7 build 的 journal decoder 固定要求 RecordVersion 2，讀到 M8 列（從投影艙出發、還沒選回家門的旅程，含走廊中尚未選門的列與 SOURCE 的列；RecordVersion 3）會讓整份
journal fail closed。存檔裡還有 M8 列時，只能用 M8 build 開；這些列全部 checked 移除（旅程收尾）之後，journal 不再含 RecordVersion 3，才可以回到 M7 build。選了回家門的列
已變回 RecordVersion 2，不影響。

### 管理員說明：哪些旅程留下單 SID 收據（M8 spec 第 14 節、7.5）

只有 UNIVERSE 一般門列（到 EXISTING 或 NEW 宇宙）與 HOME 列，在 `<save>/data/quantumchamber_home_receipts/` 留下單 SID 收據；收據的 `Session` 是該列的編碼（一般門列只帶 context 與
一筆 ledger）。SOURCE（留在當站）的旅程與未選定的整組返還不留收據；M5 從原艙出發的旅程本來就沒有收據。

### 管理員說明：回程收據與熱列不符（T4 P1、P2）

給伺服器管理員與人工驗收。依據：SDD `t4b2a-review.md`「P1 修正增量審查」、`t4p1-report.md`、`t4p2-report.md`、`t4b2b1-report.md`；技術契約見 M7 spec 文末「2026-11-17 T4 原生存檔失敗不拖垮伺服器」節。

- **什麼情況會發生**：某個 SID 的回程熱列還在 journal（旅程尚未結案），`<save>/data/quantumchamber_home_receipts/<SID>.dat` 卻與它不符或讀不出來。正常遊玩不會出現，通常是收據檔被外部改動、損壞、備份錯拼，或被其他程式鎖住、權限不足。
- **伺服器運作中的現象**：
  - 伺服器不崩潰，autosave、`/save-all`、停服照常存完其他資料、level.dat 與各世界。
  - 這座艙保持占用，熱列與收據原件都不動，不會自動覆寫或刪除收據。
  - 那一列本次沒有變動時，journal 照原樣寫出，其他旅程不受影響。
  - 那一列本次有變動時，整份 journal 不寫出、保持 dirty；處理之前全服的 journal 寫入暫停，所有旅程的 checked 提交都會失敗並退避。
- **ERROR**：logger `quantumchamber`，marker `QUANTUMCHAMBER_COLLAPSE`，帶 `session=<SID>`，開頭是 `回程收據與熱列不符（外部竄改、損壞或備份錯拼）` 或 `回程收據無法讀取或解析（…）`，後面寫明影響範圍、收據檔的絕對路徑與處理方式，並附 cause。同一段不符期間，每個 SID 的每一類只記一則；這個 SID 的收據核對通過後清除，之後再犯會再記。
- **處理方式**：伺服器運作中處理即可，不必重啟。
  - 讀不出來時，先排除讀取問題（解除鎖定、修正權限）。
  - 確認收據檔是否屬於這一列，刪除 `<save>/data/quantumchamber_home_receipts/<SID>.dat`，或還原成原本發佈的那一份。
  - 下一次存檔或 owner 重試就會恢復寫出。
- **沒處理就停服**：停服時的存檔不會因此丟出例外。如果不符的那一列本次有變動，journal 這段期間都沒有寫出，記憶體中尚未寫出的進度會回到上一份已確認的狀態；如果那一列本次沒有變動，journal 照常寫出，停服不會遺失進度。下一次開服時，strict 載入會核對全部熱列與收據，不符就拒絕開服（`SERVER_STARTED` 的 `requireHealthy`）；要先刪除或還原同一個收據檔，再開服。
- **覆蓋界線**：「那一列本次有變動又不符」只有 JUnit 證據（含運作中移除收據後恢復寫出），沒有原生跨 JVM 列（原生列 `receipt-mismatch-stop` 是「那一列未變動」的情況）；開服拒絕由 JUnit 證明 journal 載入失敗，沒有以原生列實跑。
- 其他 journal 寫入失敗（例如 Windows atomic move 的 AccessDenied）在原生存檔時記的是另一則 ERROR，開頭是 `原生存檔（autosave、/save-all 或停服）的 journal 寫出失敗：`，marker `QUANTUMCHAMBER_COLLAPSE_TICK`，訊息裡寫明收斂方式（多數由下一次存檔或 recovery 的 journal 退避重試收斂，少數寫明需要重啟）。這則 ERROR 也可能由 checkpoint 的 `server.save` 觸發（M5 投影、MEASURED 清理、HOME 收尾），不一定對應到 autosave 或指令。

### 管理員說明：永久封存的解除與親手關門才再出發（T4A）

給伺服器管理員與人工驗收。依據：SDD `t4a-v16-report.md`、`t4a-v16-review.md`；技術契約見 M7 spec 文末「2026-11-18 v1.6 遊玩條件組合裁示（依使用者裁示）」節的 A、D 與 G 第 7 點；結案紀錄見 M7 note「最新：T4A CLOSED（2026-11-18）」節。

- **永久封存的解除**：
  - 適用：這座艙在 journal 的每一列都是已 checked 的永久原因 SEALED（舊列 `EXISTING_INELIGIBLE`、`AUTHORITY_CORRUPT`、`PROJECTION_CONFLICT`、`TRANSFER_RECOVERY_REQUIRED`；HOME 列 `ENTRY_AUTHORITY_INVALID`、`AUTHORITY_CORRUPT`、`TRANSFER_RECOVERY_REQUIRED`；舊列與 HOME 列混合但全是永久封存也適用），current＝flushed，沒有 roll-forward、隔離、未確認寫入、runtime／暫占或走廊 reservation。可重試原因（含 restart-only）、DORMANT、WAITING 都不適用。
  - 做法：停用原艙（雙手空手蹲下右鍵 Controller，切換 `Enabled`）並斷電。實際電位 LOW 時，供電協調把 power state 設為 `OFF`（比較器 0）並解除保護，之後以創造模式拆除 Controller（玩家拆除只限創造模式）。重新啟用或供電就回到保護。
  - 拆除後可以在原地重建，新艙取得新的 Chamber UUID，不是 busy。舊封存列只在 registry 於同一 world key、同一 frame 仍登記同一個 Chamber UUID（ORIGIN、未拆除）時才管這扇門；GameTest 證實新艙的門（待套用門、重啟後第一次觀察、chunk 重新載入）不被舊封存列改動，新艙 PREPARE 中參與者關門照常取消。待套用門的這項核對只擋關門與套上量子膜的目標，開門類目標維持原行為（spec G 第 7 點）。ORIGIN 與未拆除兩個子條件由 GameTest `door_authority_requires_origin_and_not_destroyed` 守住（T4B Step 0）。
  - 封存列原樣保留在 journal，不歸檔、不刪除、不改原因；M4 candidate ledger、projection／allocation／discovery ledger 與既有回程收據都不動。session 本身仍沒有出口。
  - 同艙另一端的回程（HOME 列）只剩已 checked 的永久封存時，原艙的拆除防線同樣放行；GameTest 以 journal 正式入口造出 HOME 封存列驗證。HOME 永久封存的產生點與它的 ERROR 字句屬 T6。
  - ERROR：舊列進入永久原因 SEALED 時那一則，以及每個 server instance 開服時的提醒，都附上解除路徑（`CollapseService.PERMANENT_RELEASE_HINT`，開頭「解除佔地：」，並寫明封存紀錄保留在 journal）。既有片段不變。T4B Step 0 起，GameTest `rebuilt_chamber_door_ignores_released_seal_after_restart_reapply` 斷言開服時的提醒恰一則、字句含「解除佔地：」與「封存紀錄保留在 journal」（`PERMANENT_RELEASE_HINT_MISSING`）；進入時那一則仍以 log 原件確認。
  - 驗證界線：GameTest 以 `ChamberLifecycleService.setEnabled` 停用原艙，以原生 setter 移除 Controller，沒有走玩家的蹲下右鍵與創造模式拆除。兩者在程式上等價（玩家停用最後同樣經 lifecycle 的停用；創造模式拆除要求 OFF 與 `mayMutate`，再經 `dismantleOrigin` 的拆除防線），這是讀碼判定，不是實跑。
- **親手關門才再出發**：
  - 每座原艙的 Controller block entity 有持久布林 `RearmRequiresPlayerClose`（NBT，缺 key 讀成 false）。
  - 上鎖：PREPARE 期間或通道期間參與者關門的 checked 終局，在系統排入關門之前；`CLOSE_AFTER_TERMINAL` 套用之前另以冪等呼叫補設。其他終局與未選門的整組返還不上鎖。
  - 效果：上鎖期間供電協調回 `IDLE`（比較器 3），正式 start 也拒絕；停用（INVALID）優先。
  - 解鎖：只有非旁觀玩家經正式門互動、攔截結果為照一般門、整面門由開切成關時，才在延後刷新之前清除。斷電再供電、停用再啟用、系統改門、直接寫方塊與 `/reload` 都不解鎖。
  - 回家（HOME 到 A）與 B 收尾之後的上鎖屬 T6、T7，還沒有實作。

### 管理員說明：回程收尾的 B 收尾票（T4B）

給伺服器管理員與人工驗收。技術契約見 M7 spec 文末「2026-11-18 v1.6 遊玩條件組合裁示」節的 C；實作是 `HomeEntryTickets`（票 owner）與 `HomeClosure`（唯一的使用者）。

- **什麼時候取票**：只有兩種情況，而且 B 本來就載入時不取票（行為與 T4 相同）。
  - 回程已凍結結案（CloseIntent=CLOSE 已 checked），exact live B world 存在，但 B 的 home chunks 或門鄰域沒有全部載入（例如全員回家、伺服器重啟之後 B 無人）：用途 `CLOSE_CONVERGE`。CLOSE 還沒 checked（寫出待確認）時不取票。
  - 開服時曾 READY 的 `AUTHORITY_UNREADABLE` SEALED，B 沒有載入、無法核對 entry 是否恢復：用途 `RESTART_VERIFY`；核對恢復之後以 RESTART_CLOSED 收尾，同一份票繼續供收尾使用。
- **範圍與上限**：B 的 `PassageTransferPolicy.homeChunks`（≤4 refs），票等級與 A 票相同（ticket type `quantumchamber_home_entry`）；FULL 是非建立的查詢。取票前先釋放同 SID 的 A 票；每 SID 同時最多一份 A 票或 B 收尾票，server 合計 64 份／256 refs，與走廊共用 4096 coverage，覆蓋鍵是 exact world＋chunk（A 與 B 同 XZ 各記一格）。
- **租期與釋放**：每份最多 200 server ticks；FULL 的那個 tick 照原本的順序收尾（改門、原生 checkpoint、收據、再驗、checked 移除）。checked 移除、收尾失敗進退避、租期到、列不再適用、`/reload`、停服都會釋放；退避期間不持票。票不寫 NBT，重啟後依上列條件重新取得。
- **WARN／ERROR**（logger `quantumchamber`，marker `QUANTUMCHAMBER_COLLAPSE`，帶 `session=`）：
  - 取不到票：`B 收尾票取不到（A 票＋B 收尾票合計 64 份／256 refs 或與走廊共用的 4096 coverage 已滿，或停服中）`；
  - 租期內沒有就緒：`B 收尾票在 200 tick 內沒有就緒（…）`；
  - 開服收尾核對 B 時 B 已載入但端點不合法：`開服收尾核對 B：B 已載入，但端點不是 exact 合法投影（<狀態>）`。
  同一 SID 同一原因只記一則，沿回程終局 owner 的 per-SID 退避（200、400、…、12000 tick）重取；退避到上限仍失敗，每個 server instance 每 SID 再記一則 ERROR `回程收尾的 B 收尾票退避到上限（12000 tick）仍失敗，請管理員處理…`。期間結案、占用與 A 的保護都保留，不改 A，也不猜另一個 B。
- **處理方式**：確認 B 的世界與它的 chunk 能載入（世界存在、磁碟可讀），以及伺服器的 chunk 票額度沒有被其他回程或走廊占滿；之後 owner 會依退避自行重取，不必重啟。
- **驗證**：GameTest `M7HomeEntryTicketGameTests`（`close_loads_unloaded_b_with_bounded_ticket`、`close_ticket_never_full_releases_and_backs_off`、`close_ticket_budget_exhausted_warns_and_retries`、`close_ticket_released_on_reload_and_stop`、`restart_verify_ticket_loads_b_for_unreadable_seal`；T5 Step 0 加 `close_ticket_released_when_the_door_write_fails_and_backs_off`：持票、已 FULL 時 B 門寫入受控失敗，失敗那個 tick 結束時與退避期間都沒有票），JUnit `M7HomeCoverageTest.entryAndRootSameXzDifferentWorldCountSeparately`，Windows 原生列 `restart-close-unloaded-b`。永遠不 FULL、停服與開服集合以 testmod 反射模擬（換 backend、呼叫票 owner 的 `closeAll`、改本 instance 的開服集合），不是真的 chunk 載入失敗或真停服；真停服的釋放沒有另外的原生列。
- 門寫入故障案例先在 tick 結束時觀察同 SID 的 exact `CLOSE_CONVERGE` 首票，之後由 fixture 保持 B 載入，讓正式 owner 嘗試寫門；取票之前不碰 B。助載的同一個 test callback 另以同步 `getChunk`（不消耗 tick）把每個 home chunk 周圍半徑 2（5×5，多個 home chunk 時取聯集）的 chunks 載入到 FULL：原版 1.21 的正式票是 level 31（ENTITY_TICKING），要等這個範圍全部 FULL 才開始讀 entity；同步載入不改任何 chunk 的票等級。只採計同一輪觀察到的門故障、WARN 與退避，另有兩項見證：助載後半徑 2 全部 FULL（否則 `HANDOFF_FAIL_ENTITY_REGION_NOT_FULL_AT_ASSIST`；只在助載真的發生過時才用這個錯因，助載前就退避時落到其他錯因，例如 `HANDOFF_FAIL_OTHER_BACKOFF`）；門寫入失敗的瞬間仍持同一份首票、不在清理中、tick 小於租期期限（否則租期已到時是 `HANDOFF_FAIL_LEASE_EXPIRED_BEFORE_DOOR_FAULT`，其他情況是 `HANDOFF_FAIL_NO_LIVE_LEASE_AT_DOOR_FAULT`）。fixture 保持 B 載入時，租期到期不經 owner 的到期 WARN（B 已載入，owner 不讀到期記錄），所以不能只靠到期 WARN（`HANDOFF_FAIL_ENTRY_TICKET_EXPIRED`）排除「票已到期才寫門」，要靠故障瞬間的見證。正式票獨力載入 B 的最終收尾由 `close_loads_unloaded_b_with_bounded_ticket` 與原生 `restart-close-unloaded-b` 驗證；兩者都不斷言首份票在票期內完成 5×5 的 worldgen（首份票到期、退避後重取一樣會通過，spec v1.6 C 允許這條路徑）。GameTest 的冷 B 案自 T5-0 起先生成 B 地形（見下一項）；依讀碼，`close_ticket_never_full_releases_and_backs_off` 換回原生 backend 之後的收尾與原生 `restart-close-unloaded-b` 仍可能在票期內現場 worldgen。
- 冷 B 案先生成 B 地形（T5-0，使用者 2026-11-24 選「測試先生成 B 地形（建議）」）：`close_loads_unloaded_b_with_bounded_ticket`、`close_ticket_budget_exhausted_warns_and_retries`、`close_ticket_released_on_reload_and_stop`、`restart_verify_ticket_loads_b_for_unreadable_seal`、`restart_seal_with_root_stop_freezes_close_before_loading_b`、`close_ticket_releases_at_full_with_invalid_entry`、`close_ticket_releases_the_root_ticket_first` 在 B 就緒、放掉測試票之前，以同步 `getChunk`（不消耗 tick）把 B 各 home chunk 周圍半徑 2 的聯集載入到 FULL，並自檢全部 FULL（否則 `PREGEN_REGION_NOT_FULL`），之後照原流程等 B 的 home chunks 全部卸載才開始。取票當下 B 仍符合回程終局 owner 的「未載入」判定。之後由正式票獨力載入 B 的是 `close_loads_unloaded_b_with_bounded_ticket`、`restart_verify_ticket_loads_b_for_unreadable_seal`、`close_ticket_releases_the_root_ticket_first`，以及 `close_ticket_released_on_reload_and_stop` 的第三份原生票（前兩份是 FakeBackend）；`close_ticket_budget_exhausted_warns_and_retries`、`close_ticket_releases_at_full_with_invalid_entry` 在看到正式票之後由 fixture 助載；`restart_seal_with_root_stop_freezes_close_before_loading_b` 的首票是 FakeBackend，之後 B 由 fixture 載入（這一案與 `close_ticket_releases_at_full_with_invalid_entry` 的先生成只是統一前提，對判定沒有作用）。先生成讓所需地形已生成、不必在 200 tick 票期內現場 worldgen（不一定從磁碟讀：剛卸載的 chunk 可能還在卸載佇列或 IO 快取）：M7 GameTest 每 tick 至少 10 ms，200 tick 只約 2 秒，正式伺服器約 10 秒，而且玩家去過 B 時地形通常已生成。production、票期、退避、斷言與時限都不變。`close_ticket_never_full_releases_and_backs_off`（以 FakeBackend 模擬永遠不 FULL）不先生成：依讀碼，它換回原生 backend 之前已把退避歸零，第一份原生票到期後只退避 200 再重取，600 tick 內能容忍一次到期；`close_ticket_released_on_reload_and_stop` 收尾前已用掉 200 的退避，一次到期就超過 600，所以納入。`close_ticket_never_full_releases_and_backs_off` 因此仍是 GameTest 中唯一在票期內現場 worldgen 的冷 B 收尾。門故障案沿用自己的助載。每個冷 B 案收尾時輸出一行 `M7_T50_COLD_B_V1`（先生成結果、首票的 tick 與期限、首票那個 tick 結束時已 FULL 的 home chunk 數、各份票 FULL 與不再持有的 tick、checkpoint 前置就緒的 tick、checked 移除的 tick、是否重取票），只記錄、不參與判定。
- 單輪受限診斷只在上述門案收尾時輸出一筆 `M7_T50_DOOR_DIAG_V1`，附真開門故障前的正式票、租期、前一 tick 樣本與 B 就緒快照。缺失或無法安全觀察的欄位維持未知，原案例判定照舊。

- T5 Step 0 的兩平台控制案 `checked_entry_setup_logs_cause_and_keeps_assertion` 注入 checked flush 失敗，確認 fixture ERROR 只記一則、附實際 cause，原斷言仍失敗。`until_predicate_failure_keeps_projection_hook_cleanup` 在 Projection 釋票時注入例外，確認 hooks 仍清理一次，清理的兩個例外一起附在原判斷式例外上。

### >4096 趟回程歷史（T4 B2b-2，plan Task 4 :265、V10）

`M7HomeHistoryScaleTest.moreThan4096DistinctHomeTripsKeepSingleFileHistoryWithoutDirectoryScan`（JUnit，`m7-inventory.json` 的 `scale.portable.junit`，兩平台都跑；T4 B2b-5 起不在 M7 gate 內，改在獨立的規模段執行，見下方「規模測試獨立一段」）：4100 個互異 SID 各自經 admission 的同名檔查詢與同卷探測、CLOSE 列進熱 journal、正式 `publishOrVerify` 發布、正式 checked 移除（`terminateHome`，`finishHomeClose` 核過 proof 後的同一個本體）。之後舊 SID（前、中、4096 邊界前後、最後）以「旅程識別碼已有歷史」拒絕重用、新 SID 仍可 admission；抽樣的舊收據 exact 讀回、位元組自發布後不變。禁止全目錄掃描以 instrumentation 證明：收據 store 建在委派預設檔案系統的 `ListingProbe` 上，記錄目錄列舉與碰到別的 SID 收據檔的每一次存取，整段必須都是 0；把 `read` 改成列舉目錄的 mutation 被 `RECEIPT_DIRECTORY_LISTED` 殺掉。不虛增歷史計數：每趟移除後 journal 位元組都回到同一份空 schema6，`data` 底下只有 journal 與收據目錄，收據目錄恰為 4100 個 `<sid>.dat`（事後從磁碟數出）。Windows 本機原本約 46～54 秒（每趟 11～13 ms）；T4 B2b-4 起 admission 與 CLOSE 列落盤／開服 strict 載入只在 strict 趟做（見下方「strict 趟抽樣」），約 28 秒（每趟約 7 ms）。限制：JUnit 拿不到 owner 的 mint／proof，CLOSE 列以 journal fixture 放入；B 門、原生 checkpoint 與 proof 由 M7 GameTest 與原生列（T4B 起 47 列，T5-5 起 57 列）負責。

分段（T4 B2b-3，I-1）：Gradle 的 `test` task 原本執行期間不輸出任何東西，4100 趟集中在一個方法時，Windows CI 上整段 M7 JUnit 對 `M7Runtime` 的「90 秒無輸出就判卡住」是一段長靜默（CI 44097956125 以 `reason=idle` 失敗，idle 90.03 秒）。現在兩處一起處理，idle 90 秒與總時限 600 秒都不變：

- `build.gradle` 的 `test` 開 `testLogging { events 'started', 'passed', 'failed' }`：Gradle console 即時印出每個案例的開始與結果。不開 `showStandardStreams`，測試自己的 stdout 仍只進 XML。全部 JUnit 的 gate 都會多出這些事件列。
- `M7HomeHistoryScaleTest` 依序拆成 `tripsBlock01Of10`～`tripsBlock10Of10`（各 410 趟）與最後的 `moreThan4096DistinctHomeTripsKeepSingleFileHistoryWithoutDirectoryScan`（admission、讀回、磁碟計數），共 11 個方法，`m7-inventory.json` 同步列出（T4 B2b-5 起在 `scale.portable.junit`）。`@TestInstance(PER_CLASS)`＋`@TestMethodOrder(OrderAnnotation)` 共用同一份累積狀態，存檔目錄是 static `@TempDir`（非 static 的 `@TempDir` 欄位在 JUnit 5.10 每個方法都會重新注入）。拆段本身沒有改每一趟的步驟與斷言、4100 趟的數量（T4 B2b-4 的抽樣見下段）；每段開頭與最後一個方法都先核對前面的趟數全部完成（`BLOCK_ORDER`），一段失敗之後其餘各段都以具名錯因失敗，也不能只單獨跑其中一個方法。本機每段約 5 秒（T4 B2b-4 之後約 2.7 秒）。

strict 趟抽樣（T4 B2b-4，B2b3-M1）：CI 44107563893 的「執行 M7 獨立 GameTest」step 耗時 491 秒（加入 scale 測試之前 115～235 秒），600 秒總時限的餘量偏緊。600 秒與 idle 90 秒依使用者裁示都不改，改為降低每趟成本：

- strict 趟：第 0 趟、各段的第一趟與最後一趟、`samples`（0、1、2050、4095、4096、4099），以及每 64 趟（`STRICT_STRIDE`），共 86 趟，在 setUp 依規則固定。strict 趟照原本的完整步驟：admission 的同名檔查詢與同卷探測、CLOSE 列以正式 writer（`SessionJournalStore.write`）落盤、開服 strict 載入（`SessionRecoveryState.load`，含預算與這一列自己的收據核對）。
- 其餘 4014 趟：CLOSE 列以同一份 data NBT 在記憶體 strict decode（`SessionRecoveryState.fromNbt`）放進熱 state，不落盤、不重讀。
- 不抽樣：4100 趟每一趟都走正式 `publishOrVerify` 與正式 checked 移除 `terminateHome`；每一趟之後的 REMOVED、熱列清空、移除時寫出的 journal 位元組等於空 schema6、列舉 0、碰到別的 SID 0 都照舊；最後一個方法的舊 SID 拒絕、新 admission、exact 讀回、磁碟計數不變，另核 strict 趟恰好全部執行（`STRICT_SAMPLE`）。「熱 journal 檔先有這一列、移除後回到空」的磁碟層級證據只在 strict 趟。
- 規則鎖定（T4 B2b-5，B2b4-M1）：最後一個方法另核各段的首趟與末趟都是 strict 趟，而且 strict 趟恰為 86 趟（`STRICT_TRIPS`，`STRICT_SAMPLE`）。把 `STRICT_STRIDE` 調大或刪掉首尾條件，strict 趟會變少、首尾也失去磁碟層級的證據，現在都會以 `STRICT_SAMPLE` 失敗。
- 本機（Windows）XML 總計 53.7 秒 → 約 28 秒。下限是正式發布與移除本身（剖析約每趟 6.3 ms，佔原本每趟成本約一半），所以剩下的成本無法再以抽樣降低。

### 規模測試獨立一段（T4 B2b-5）

使用者 2026-11-18 裁示「規模測試獨立一段」：CI 44117707536（`926425c`）的 Windows「執行 M7 獨立 GameTest」step 耗時 494 秒，其中 `M7HomeHistoryScaleTest` 204.5 秒、GameTest 177.4 秒，離 600 秒總時限只剩約 100 秒。`M7HomeHistoryScaleTest` 因此從 M7 gate 拆出、另外執行。M7 gate 與規模段的總時限都是 600 秒、idle 都是 90 秒，數值沒有改；測試內容不變（4100 趟、正式發布與移除、各項斷言、11 段順序）。

- exact 集合（`m7-inventory.json` schema 4）：
  - M7 gate（`m7-ci-gametest.ps1 -Segment Main`；當時是預設值，2026-11-25 起必須明確指定，GameTest 也拆成兩段，見下方「M7 GameTest 拆段」）：`portable.junit`＋`<平台>.junit`（不含規模測試），GameTest 與兩個 JAR 照舊；
  - 規模段（`-Segment Scale`）：`scale.portable.junit`＋`scale.<平台>.junit`，目前是 `M7HomeHistoryScaleTest` 的 11 個方法與 `M7ExploreBudgetScaleTest` 的 4 個方法（M8 T4、T5 Step 0），兩平台都跑。
  - Gradle 的 `--tests` 由各段的 class 集合產生，兩段的 class 必須互斥（`M7_JUNIT_SEGMENT_OVERLAP`）。`src/test/java` 內每個 `M7*Test.java` 都要列入 Main 或 Scale（`M7_JUNIT_CLASS_UNLISTED`）；兩段的聯集必須與 class 集合（`M7_JUNIT_CLASS_SET`）、方法集合（`M7_JUNIT_DECLARATION_SET`）各自完全一致。
  - 一般無參數 `void` 測試支援 `@Test`、`@org.junit.jupiter.api.Test` 與 `public`、`final` 等合法修飾詞。`@ParameterizedTest`、`@RepeatedTest`、`@TestFactory`、`@TestTemplate` 等未支援的宣告，以 `M7_JUNIT_DECLARATION_FORM` 和實際 class／註解名稱拒絕。
- 執行：
  - Windows：`m7-ci-gametest.ps1 -Segment Scale` 呼叫 `gates.ps1 -Mode M7ScaleRuntime`，以既有的 `Invoke-Gradle` 執行 `test --tests <規模段 class> --rerun-tasks`。總時限 600 秒、idle 90 秒，與 `M7Runtime` 用同一套 M6 deadline；只跑 JUnit（`runtimeLogMode junit`），不啟動 Minecraft。
  - Ubuntu：與 Main 段相同，直接呼叫 Gradle（輸出在 `gradle.log`），腳本內沒有 600／90 判定，只受 job 的 90 分鐘限制。
  - 本機 gate：`gates.ps1 -Mode M7ScaleTest -Label <唯一標籤>`（root 底下的 `m7-scale`）。`-Mode M7GameTest` 不再執行規模測試。
- 證據與驗證：
  - 格式與 Main 段相同：`raw/junit/*.xml`、`inputs.json`、`summary.json`。`inputs.json` 新增 `segment`（兩段都有）；`-VerifyOnly` 指定的 `-Segment` 與它不符時是 `M7_INPUT_IDENTITY`。
  - 規模段只收 JUnit XML（同一個 `TEST-dev.quantumchamber.*.M7*.xml` glob）。有 GameTest XML、runtime log 或 JAR，XML 數量不符，或不是本次寫出的，都是 `M7_NOT_CURRENT`。summary 的 `scope` 是 `m7_scale`，欄位集合必須恰等於重算的結果（`M7_SAVED_SUMMARY`）。
  - 規模段 SelfTest 的反例：`junit-drop`（`M7_JUNIT_SET`）、`junit-skip`（`M7_JUNIT_NOT_PASS`）、`wrong-segment` 與 `wrong-head`（`M7_INPUT_IDENTITY`）、`hash`（`M7_INPUT_HASH`）、`summary-junit-cases`（`M7_SAVED_JUNIT_CASES`）、`summary-scope` 與 `summary-extra-field`（`M7_SAVED_SUMMARY`），以及 `live-head-mismatch`。Main 段的 SelfTest 也多了 `wrong-segment`。
  - 兩段的宣告 SelfTest 接受 `@Test public final`，並分別核對未列 class 與列入 class 卻混有 `@ParameterizedTest` 時的具名錯因。
  - 輸出行：`M7_SCALE_VERIFIED PASS platform=<平台> junit=15 launched=… HEAD=…`。
- CI（`m7-validation`，Windows 與 Ubuntu matrix）：在原本的「確認 M7 精確集合與隔離」之後新增「執行 M7 規模測試」（`-Segment Scale -OutputRoot .superpowers/m7-scale`）與「確認 M7 規模測試精確集合」（`-VerifyOnly -SelfTest`），證據另存 artifact `m7-scale-<平台>`（`.superpowers/m7-scale/**`）。原本的 step 與 artifact `m7-validation-<平台>` 沒有改。T5-0 起（使用者 2026-11-24 指示先以 Windows 為主），`m7-validation` 的 Ubuntu 那一格與 Ubuntu `build` 照跑但不擋 workflow（job 層 `continue-on-error`）；Ubuntu 失敗時 run 層的 conclusion 仍可能是 success，判讀時逐 job 看 Windows 各 job 的 conclusion，Ubuntu 只照錄。
  - T5 Step 0（B2b-5 審查 M2）：這兩個規模段 step 加 `if: ${{ !cancelled() }}`，前面的 Main 段（或編譯）失敗時規模段照跑，兩段互不連坐（Main 段失敗時 job 仍是失敗）；step 時限執行 20 分、驗證 10 分（Ubuntu 原本只受 job 的 90 分鐘限制；Windows 另有 `Invoke-Gradle` 的 600 秒）。
- run-all：`m7-home` 之後緊接新 step `m7-scale`（執行，再 `-VerifyOnly -SelfTest`；root 是 `<run root>/m7-scale`）。`summary` step 在 `M7_FINAL_PROOF` 之後唯讀重驗同一個 root（不跑負控，`M7_SCALE_FINAL_PROOF`），結果寫進 `summary.json` 新增的 `m7HomeScale`（在 `m7HomeNative` 之後），`SUMMARY` 行尾加 `m7scale=PASS:15`。其他 step 與 `summary.json` 既有欄位沒有改；`m7Home` 的 `junitCases` 不再含規模測試，Windows 從 59 個變成 48 個。

### M7 GameTest 拆段（使用者 2026-11-25 裁示「拆成兩段」）

CI 45508192969（`852f27c`）的 Windows「執行 M7 獨立 GameTest」step 耗時 602 秒（Gradle 597 秒，`Invoke-Gradle` 總時限 600 秒），超過約 450 秒的回報線；T5-3 fix2 再加 2 案，T5-4～T7 的案例大多也會加在 `M7HomeCorridorGameTests`。使用者選「拆成兩段」：M7 GameTest 依測試類別拆成兩段，各自一次 Gradle 呼叫、各自的總時限 600 秒與 idle 90 秒（數值沒有改），約 450 秒的回報線改為逐段計算。測試內容、斷言與時限都不變；遊戲程式沒有改。

- 分配（`m7-inventory.json` schema 5 的 `gametestSegments`，段名區分大小寫）。本機的 `m7-ci-gametest.ps1`、testmod mixin、`gates.ps1 -Mode M7GameTest` 與 run-all 都從這份清單讀段名；CI 不是，`m7-validation` 的 step 依段名寫死（目前是 `Main`、`Corridor`、`Select`、`Passage`、`HomeDoor`、`Entry`、`EntryTrip`、`ExploreSelect`、`ExploreDoor`、`ExploreTrip`、`ExploreEntry`、`PrepareWait`，見下一節、「M7 GameTest 第五段 Passage」「M7 GameTest 第六段 HomeDoor」與「M7 GameTest 第七段 Entry、第八段 EntryTrip」）。日後加段（或改段名、改順序）時，除了改清單，還要在 `m7-validation` 新增該段的執行、驗證、上傳三個 step，並更新「確認 M7 精確集合與隔離」裡的段名守門（見下方 CI）與最後一個 step「確認 M7 各 GameTest 段都已執行」的段名字串（T5-5 Step 0，見「M7 各段的最後重驗與 ci-rule-check fixture」）；只改清單時，CI 會以 `M7_CI_SEGMENT_SET` 失敗，不會靜默少跑新段：
  - `Main`：`M7HomeSpikeGameTests`、`M7HomeClosureGameTests`、`M7HomeEntryTicketGameTests`，另含全部非規模 JUnit（`portable.junit`＋`<平台>.junit`）與兩個 JAR。
  - `Corridor`：`M7HomeCorridorGameTests`、`M7HomeAuthorityGameTests`、`M7RearmGameTests`、`M7SealReleaseGameTests`，只跑 GameTest（不跑 JUnit、不封裝）。（兩段時期；T5-4 加第三段之後 `M7HomeAuthorityGameTests` 移到 `Select`，見下一節。）
  - 理由：會繼續長大的是走廊類別，所以它那一段只配較輕的類別，留最多餘量；`Main` 留收尾類（Closure、B 收尾票）與 Spike（平台／scope 基線，也是 `ci-rule-check.ps1` M7 fixture 的 source mutation 對象）。兩段在 Ubuntu 也都有案例（走廊類別全是 `_windows`）。以 CI 45508192969 的各案 time、每 batch 約 0.73 秒、固定開銷（編譯、開服、停服；Main 另加 JUnit 與封裝）估 Windows CI：`Main` 約 367 秒、`Corridor` 約 328 秒；派工建議的「走廊＋B 收尾票一段」約 378／317 秒，走廊那段的餘量較少。
- 預期數字（T5-5 之後；`Select` 段與三段的分配見下一節）：

  | 段 | Windows JUnit | Windows GameTest | Ubuntu JUnit | Ubuntu GameTest |
  |---|---|---|---|---|
  | `Main` | 64 | 36 | 64 | 35 |
  | `Corridor` | 0 | 37 | 0 | 13 |
  | `Select` | 0 | 28 | 0 | 6 |
  | `Scale`（不變） | 11 | 0 | 11 | 0 |

  三個 GameTest 段合計 Windows 101、Ubuntu 54。T5-4 fix1 之後是 `Main` JUnit 59、`Select` 25、合計 Windows 98；T5-5 在 `portable.junit` 加 `M7HomeAttachActionTest` 5 案（兩平台），在 `M7HomeSelectGameTests` 加 3 案（全是 `_windows`）。拆成兩段時（`62dacdd` 之後）是 `Corridor` 41／18、合計 Windows 77、Ubuntu 53（與拆段前相同）；T5-4 Step 0 之後 `Corridor` 43／19、合計 79／54。
- 段名與清單的核對（啟動前與 `-VerifyOnly` 都做）：
  - `m7-ci-gametest.ps1 -Segment` 必須明確指定（`Scale` 或 `gametestSegments` 的段名，目前是 `Main`、`Corridor`、`Select`、`Passage`、`HomeDoor`、`Entry`、`EntryTrip`、`ExploreSelect`、`ExploreDoor`、`ExploreTrip`、`ExploreEntry`、`PrepareWait`），不再有預設值；不給是 `M7_SEGMENT_REQUIRED`，不在清單（含大小寫不同）是 `M7_SEGMENT_UNKNOWN`。`inventory` 不是 schema 5 是 `M7_INVENTORY_SCHEMA`。
  - 每段至少一個 `M7*GameTests` 類別（`M7_GAME_SEGMENT_FORM`）；同一類別不得出現兩次（`M7_GAME_SEGMENT_OVERLAP`）；原始碼宣告 `m7_home` GameTest 的類別都要列入某一段（遺漏是 `M7_GAME_SEGMENT_CLASS_UNLISTED`），列入的類別都要有宣告（`M7_GAME_SEGMENT_CLASS_UNDECLARED`），不分平台；本段在本平台至少一案（`M7_GAME_SEGMENT_EMPTY`）。
  - 本平台全部 M7 GameTest 與原始碼宣告的 exact 核對（`M7_DECLARATION_SET`）照舊對每一段都做；各段的 exact 集合是其中屬於本段類別的部分。
- 同一個 JVM 內的選取：`build.gradle` 的 `gameTestM7` 把 `-Pm7GameSegment`（沒給是 `disabled`）轉成 `-Dquantumchamber.m7game.segment`，並以 `-Dquantumchamber.m7game.inventory` 傳入同一份 `m7-inventory.json`。`M4LegacyGameTestFilterMixin` 的 M7 分支在平台篩選之後只留該段類別的案例：段名不在清單（`M7_SEGMENT_UNKNOWN`）、清單讀不到或格式不符（`M7_SEGMENT_INVENTORY`、`M7_SEGMENT_FORM`）、類別重複（`M7_SEGMENT_OVERLAP`）、JVM 內 `m7_home` 的類別集合與各段聯集不符（`M7_SEGMENT_CLASS_SET`）、選到 0 案（`M7_SEGMENT_EMPTY`），都在開跑前丟出。（原本另有「本段選到的類別與清單不符」的 `M7_SEGMENT_CLASS_MISMATCH`，但選到的類別由同一份清單篩出、必然相等，T5-5 Step 0 依拆段審查 M3 刪除；XML 的類別另由 `m7-ci-gametest.ps1` 核對。）類別以 `TestFunction.templatePath()` 的前綴辨識（原版 `TestFunctions`：類別 simple name 小寫＋「.」＋方法名稱小寫），不由 batch 名稱推斷。`onlyBatches`（RED 取證用）照舊在之後套用。
- 證據與驗證：
  - 各段自己的 OutputRoot。`Main` 的格式不變，summary 多 `segment` 欄位（`inputs.json` 本來就有）。
  - `Corridor` 只收本次的 GameTest XML 與 runtime；有 JUnit XML 或 JAR 輸入、數量不符或不是本次寫出的，都是 `M7_NOT_CURRENT`。summary 的欄位集合必須恰等於重算的結果（`M7_SAVED_SUMMARY`）。
  - XML 先核類別、再核 exact 集合：混入其他段的類別是 `M7_GAME_SEGMENT_FOREIGN`，不屬於任何段的 M7 類別是 `M7_GAME_SEGMENT_CLASS_EXTRA`，本段在本平台應有的類別缺席是 `M7_GAME_SEGMENT_CLASS_MISSING`；其他差異仍是 `M7_GAME_SET`。拆段前的單一 root（77 案）以 `-Segment Main` 驗證會以 `M7_GAME_SEGMENT_FOREIGN` 拒絕。
  - 輸出行：`M7_VERIFIED PASS platform=<平台> segment=<段> junit=<n> gametest=<n> launched=… HEAD=…`。
- SelfTest（`-VerifyOnly -SelfTest`）：既有反例全部保留、錯因不變。兩個 GameTest 段另加 `wrong-game-segment`（manifest 換成另一段，`M7_INPUT_IDENTITY`）、`foreign-class`（混入另一段的類別）、`class-missing`（少一個本段類別）、`class-extra`（多一個不屬於任何段的 M7 類別）、`summary-segment`（`M7_SAVED_SUMMARY`），以及只改記憶體複本的清單負控 `segment-positive`、`segment-unknown`、`segment-unknown-case`、`segment-overlap`、`segment-class-missing`、`segment-class-extra`、`segment-form`、`segment-empty`。`Corridor` 沒有 JUnit／JAR 的反例，改核 `junit-present`（`M7_NOT_CURRENT`）與 `summary-extra-field`（夾帶 `junitCases`，`M7_SAVED_SUMMARY`）。各段共 28 例（`Main` 原本 15 例；`Scale` 13 例不變）。T5-5 Step 0（拆段審查 M7）起，每個 GameTest 段另加 `stale-gametest`（manifest 的 gametest 輸入標成 `fresh=false`，`M7_NOT_CURRENT`；各段在同一個 build 目錄共用 `build/gametest-m7-results.xml`，前一次留下的 XML 只靠 `fresh` 擋），各段共 29 例。
- 執行：
  - Windows：`gates.ps1 -Mode M7Runtime -M7Segment <段>`。`Main` 執行 `test --tests <Main JUnit class> runGameTestM7 remapJar remapSourcesJar`，其他段只執行 `runGameTestM7`；都帶 `-Pm7GameNonce`、`-Pm7Head`、`-Pm7GameSegment` 與 `--rerun-tasks`，每段各自的總時限 600 秒、idle 90 秒。
  - Ubuntu：同樣的 task 直接呼叫 Gradle（`gradle.log`）。依「Windows 優先驗證」，Ubuntu 結果只照錄、不擋。
  - 本機 gate：`gates.ps1 -Mode M7GameTest -Label <唯一標籤>` 依清單順序逐段執行（root 底下的 `m7`、`m7-corridor`、`m7-select`、`m7-passage`），一段失敗不影響其他段，最後以 `M7_GATE_FAILED：<段>（原因）` 列出；`-M7Segment <段>` 只跑指定的那一段。
  - 手動：

    ```powershell
    pwsh -NoProfile -File scripts/verification/m7-ci-gametest.ps1 -Platform Windows -Segment Main -ExpectedHead <完整SHA> -OutputRoot .superpowers/<root>/m7
    pwsh -NoProfile -File scripts/verification/m7-ci-gametest.ps1 -Platform Windows -Segment Main -VerifyOnly -SelfTest -ExpectedHead <完整SHA> -OutputRoot .superpowers/<root>/m7
    pwsh -NoProfile -File scripts/verification/m7-ci-gametest.ps1 -Platform Windows -Segment Corridor -ExpectedHead <完整SHA> -OutputRoot .superpowers/<root>/m7-corridor
    pwsh -NoProfile -File scripts/verification/m7-ci-gametest.ps1 -Platform Windows -Segment Corridor -VerifyOnly -SelfTest -ExpectedHead <完整SHA> -OutputRoot .superpowers/<root>/m7-corridor
    ```

- CI（`m7-validation`）：「執行 M7 獨立 GameTest」與「確認 M7 精確集合與隔離」改帶 `-Segment Main`（step 名稱、root `.superpowers/m7-own` 與 artifact `m7-validation-<平台>` 不變）。之後新增「執行 M7 走廊段 GameTest」（`-Segment Corridor -OutputRoot .superpowers/m7-corridor`，`if: ${{ !cancelled() }}`、20 分）與「確認 M7 走廊段精確集合與隔離」（`-VerifyOnly -SelfTest`，`!cancelled()`、10 分），證據另存 artifact `m7-corridor-<平台>`。前一段失敗時其他段照跑、互不連坐（job 仍是失敗）。規模段的 step 不變。
  - 拆段 fix1（審查 I1、M1）：「確認 M7 精確集合與隔離」開頭先核清單的段：`gametestSegments` 的段名依清單順序（不排序）以逗號串接，必須 `-ceq 'Main,Corridor'`（兩段時期；三段之後是 `Main,Corridor,Select`，見下一節）；多一段、少一段、改名或改順序都以 `M7_CI_SEGMENT_SET` 失敗（訊息附實際的段名）。`ci-rule-check.ps1` 的 M7 fixture 逐字執行這個 step，所以也會執行到這道守門。Main 的執行 step 另加 `timeout-minutes: 20`、驗證 step 加 `timeout-minutes: 10`，與走廊段、規模段相同（job 的 90 分仍是最後上限）。
- run-all：`m7-home`（`Main`）之後依清單接 `m7-corridor` step（執行，再 `-VerifyOnly -SelfTest`；root `<run root>/m7-corridor`），再接原本的 `m7-scale`。`summary` step 的 `M7_FINAL_PROOF` 改帶 `-Segment Main` 並核 `segment=Main`；之後唯讀重驗其他段（`M7_SEGMENT_FINAL_PROOF`），各段的 `gameCases` 互斥、聯集恰為 `m7-inventory.json` 的全部 Windows M7 GameTest（`M7_SEGMENT_COVERAGE`，漏跑任何一段都不會通過）。結果寫進 `summary.json` 新增的 `m7HomeSegments`（`m7Home` 仍是 `Main`，所以它的 `gameCases` 從 77 變成 36），`SUMMARY` 行尾加 `m7game=Main:36,Corridor:37,Select:28`（T5-5 之後；T5-4 fix1 之後是 `Select:25`；兩段時期是 `m7game=Main:36,Corridor:41`）。其他段的 root 缺席時以 `M7_SEGMENT_FINAL_PROOF：<段> root 缺席（<路徑>）` 失敗（T5-5 Step 0，拆段審查 M4；原本是讀不到 `summary.json` 的本地化 IO 訊息）。
- 約 450 秒的回報線逐段計算：Windows CI 的「執行 M7 獨立 GameTest」（`Main`）與「執行 M7 走廊段 GameTest」（`Corridor`）任一個 step 超過約 450 秒就先回報；本機也是逐段計算。（兩段時期；三段之後見下一節最後一點。）

### M7 GameTest 第三段（T5-4，使用者 2026-11-25「加第三段（建議）」）

T5-4 新增 `M7HomeSelectGameTests`（13 案，全是 `_windows`；T5-4 fix1 補 6 案成為 19 案，T5-5 再加 3 案成為 22 案）。照較高的 CI 基準（`971bbb8`：Main 337 秒、Corridor 351 秒）估，放進任一個既有段都會超過約 400 秒，使用者選加第三段。本節取代上一節的分配與預期數字；上一節其餘規則（段名核對、同 JVM 選取、證據、SelfTest、執行方式）對三段都照舊適用，只有段名序列與 CI step 改變。

- 分配：
  - `Main`：`M7HomeSpikeGameTests`、`M7HomeClosureGameTests`、`M7HomeEntryTicketGameTests`（不變），另含全部非規模 JUnit 與兩個 JAR。
  - `Corridor`：`M7HomeCorridorGameTests`、`M7RearmGameTests`、`M7SealReleaseGameTests`。
  - `Select`：`M7HomeSelectGameTests`、`M7HomeAuthorityGameTests`，只跑 GameTest。
  - `M7HomeAuthorityGameTests` 由 `Corridor` 移到 `Select` 的理由：`M7HomeSelectGameTests` 全是 `_windows`，單獨成段在 Ubuntu 會選到 0 案（`M7_GAME_SEGMENT_EMPTY`）；Authority 是兩平台都跑的類別，讓三段在兩平台都有案例，同時把 Corridor 的時間移一些到新段。
- 預期數字（T5-5 之後）：

  | 段 | Windows JUnit | Windows GameTest | Ubuntu JUnit | Ubuntu GameTest |
  |---|---|---|---|---|
  | `Main` | 64 | 36 | 64 | 35 |
  | `Corridor` | 0 | 37 | 0 | 13 |
  | `Select` | 0 | 28 | 0 | 6 |
  | `Scale`（不變） | 11 | 0 | 11 | 0 |

  三個 GameTest 段合計 Windows 101、Ubuntu 54（T5-5 之後；T5-4 fix1 之後是 `Main` JUnit 59、`Select` 25、合計 98；T5-4 本體時是 `Select` 19、合計 92）。T5-5 新增的 3 個 `Select` 案（`home_arming_quarantined_keeps_lock_until_converged`、`home_arming_rejected_before_write_releases_at_once`、`selected_corridor_death_returns_to_exact_b`）的 batch 都是 `_windows`，列在 `windows.gametest`，Ubuntu 不變。
- CI（`m7-validation`）：在走廊段的兩個 step 之後新增「執行 M7 選門段 GameTest」（`-Segment Select -OutputRoot .superpowers/m7-select`，`if: ${{ !cancelled() }}`、20 分）與「確認 M7 選門段精確集合與隔離」（`-VerifyOnly -SelfTest`，`!cancelled()`、10 分），證據另存 artifact `m7-select-<平台>`（`if: always()`）。「確認 M7 精確集合與隔離」開頭的段名守門改為：段名依清單順序串接，`-cne 'Main,Corridor,Select'` 就丟出 `M7_CI_SEGMENT_SET`（也就是必須區分大小寫地恰等於這個字串）。前一段失敗時其他段照跑、互不連坐（job 仍是失敗）。
- SelfTest：`Select` 段與 `Corridor` 段同一套 28 例（T5-5 Step 0 起加 `stale-gametest`，29 例；GameTest 段的反例 `wrong-game-segment`、`foreign-class`、`class-missing`、`class-extra`、`summary-segment` 與清單負控都依清單自動套用；沒有 JUnit／JAR 的段另核 `junit-present`、`summary-extra-field`）。T5-4 加段時腳本沒有改；`stale-gametest` 是 T5-5 Step 0 改 `m7-ci-gametest.ps1` 加的（見上一節的 SelfTest）。
- 本機：`gates.ps1 -Mode M7GameTest` 依清單逐段執行，root 底下是 `m7`、`m7-corridor`、`m7-select`；run-all 依清單接各段，`SUMMARY` 行尾是 `m7game=Main:36,Corridor:37,Select:28`（T5-5 之後；T5-4 fix1 之後是 `Select:25`）。
- 約 450 秒的回報線逐段計算，三段（`Main`、`Corridor`、`Select`）任一個 Windows CI step 超過約 450 秒就先回報。T5 結案時的實測（`eedf2fc`）：本機完整 run-all `run-all-a366fc3e…` 的 step 秒數 Main 163.8、Corridor 110.3、Select 101.0（Scale 47.6）；CI 46173905988 的 Windows 執行 step Main 299、Corridor 253、Select 247（Scale 189）秒。

### M7 各段的最後重驗與 ci-rule-check fixture（T5-5 Step 0）

T5-4 品質審查 M-12、拆段 fix1 複審新 M1、拆段審查 M2／M5 的整理（`053a1a1` 驗證腳本、CI 與 README；`9e421c8` testmod）。遊戲程式沒有改；testmod 只做整理（proof 案的具名 finding、觀察者的結束條件、刪除不會觸發的 `M7_SEGMENT_CLASS_MISMATCH`），不加案、不移案。既有的時限都沒有改；新增的上限是最後一個 step 的 10 分與 fixture 子程序的 900 秒（見下）。`053a1a1` 的 commit 訊息寫「時限都沒有改」，指的是既有時限。
- 同屬 T5-5 Step 0 的 `42877e8`：依使用者 2026-11-26 裁示「記錄，上限調到 45 分鐘（建議）」，把 `windows-native` 的「Windows 原生建置與 GameTest」（default GameTest）step 上限由 30 分調到 45 分。起因是 CI 45776041411（head `05e6b1c`）這一步因 runner 變慢跑滿 30 分鐘被逾時結束，原判 FAIL 保留。job 的 90 分、其他 step，以及 M7 `Invoke-Gradle` 的 600 秒／idle 90 秒都不變。

- CI（`m7-validation`）：在「確認 M7 規模測試精確集合」之後、上傳 step 之前，新增最後一個 `if: ${{ !cancelled() }}` step「確認 M7 各 GameTest 段都已執行」（10 分）。
  - 理由：「確認 M7 精確集合與隔離」沒有 `if:`，Main 的執行 step 失敗時它依預設不執行，開頭的段名守門也跟著略過（job 仍是失敗）；而段名守門只比清單與固定字串，刪掉某段的 step、或加段時連守門字串一起改卻忘了加 step，CI 仍會是綠的。
  - 內容：不論前面成敗都再核一次段名（`M7_CI_SEGMENT_SET`，與「確認 M7 精確集合與隔離」開頭那道相同，那道保留作早期提示），再依 `gametestSegments` 的順序逐段以 `-VerifyOnly` 重驗該段的 root（`Main` 是 `.superpowers/m7-own`，其他段是 `.superpowers/m7-<段名小寫>`；不跑負控，負控在各段自己的驗證 step）。root 缺席是 `M7_CI_SEGMENT_FINAL_PROOF：<段> root 缺席（<路徑>）`，root 在但沒有 `summary.json`（該段的執行 step 沒有通過）是 `M7_CI_SEGMENT_FINAL_PROOF：<段> root 沒有 summary.json（…）`。
  - 加段、改名或改順序時，除了該段的執行、驗證、上傳三個 step，這個 step 的段名字串也要一起改。
- `ci-rule-check.ps1` 的 M7 fixture（拆段審查 M2）：
  - `-M7Segment Main|Corridor|Select|Passage`（預設 `Main`；`Passage` 是 T6-1 加的）各自只接受該段的驗證 step（「確認 M7 精確集合與隔離」「確認 M7 走廊段精確集合與隔離」「確認 M7 選門段精確集合與隔離」「確認 M7 Passage 段精確集合與隔離」），不符是 `M7_FIXTURE_STEP`。`-M7GameTestXml` 給該段 root 的 `raw/gametest.xml`，fixture 把整個 root（`raw/`、`inputs.json`、`summary.json`）放到該 step 的 OutputRoot，再逐字執行 step 原文；給了別段的 root，step 原文以 `M7_INPUT_IDENTITY` 拒絕。`-Mutation drop|skip|fail|wrong-scope` 照舊只改 fixture 內的副本。
  - `-M7Segment Final` 對應「確認 M7 各 GameTest 段都已執行」，改以 `-M7SegmentRoots <root>,<root>,…` 給各段的 root（段名取自各 root 的 `inputs.json`，同一段給兩個是 `M7_FIXTURE_ROOTS`）；故意少給一段，step 原文以 `M7_CI_SEGMENT_FINAL_PROOF：<段> root 缺席` 拒絕。`Final` 不接受 `-M7GameTestXml` 與 `-Mutation`。
  - 執行 step 的子 pwsh 加 `-NonInteractive`，stdin 立即關閉（不繼承呼叫端的 stdin），等待上限 900 秒；逾時只結束這個子程序並記 FAIL（`M7_FIXTURE_TIMEOUT`）。`M7_PLATFORM`／`GITHUB_SHA` 只設在子程序的環境。`result.json` 新增 `m7Segment` 與 `m7Sources`（各段 root 與 `inputs.json`／`summary.json`／XML 的 SHA-256）。
  - run-all 的 `$ciCases` 沒有 M7 fixture 案；M7 fixture 由 SDD 驅動另外執行，不在完整回歸內。T5-5 起（設計稿第 10 節）在最終 code pin 上以 SDD 驅動，對最終完整 run-all 的三段 root 依序跑三段驗證 step 的正例、`Final` 正例與缺 `Corridor` 段的負例（預期 `M7_CI_SEGMENT_FINAL_PROOF`），結果另行採計；之後再改 workflow、`gates.ps1` 或 `m7-ci-gametest.ps1` 就要重跑。M9 Step0b（`8a1929e`）起複製清單多 `gate-evidence.ps1`，`8a1929e` 之前產生的 root 不能再用，給的 root 也必須是在 repo 目前的 HEAD 產生的（見「完整回歸跨本機午夜：改讀當次日誌」）。
  - 非 M7 路徑（T5-5）：執行 step 的子 pwsh 改由 `Invoke-CiRuleStep` 啟動與等待，比照上面的 M7 路徑。stdin 立即關閉（原本繼承呼叫端的 stdin）；stdout 與 stderr 都非同步讀取；等待上限 900 秒（原本 stderr 同步讀取、`WaitForExit()` 沒有上限，子程序卡住時 ci-rule-check 跟著卡住）；逾時只結束這個子程序（含它的子程序樹），exit code 記 -1、輸出開頭是 `CI_RULE_TIMEOUT`，verdict 是 FAIL。判定仍只看 exit code，沒有改；M7 路徑沒有改。
- gate 的 `result-build/` 是 build 目錄的快照（拆段審查 M5，T5-5 Step 0 選擇只註明、不改程式）：`gates.ps1` 在 gate 結束時把當時 `build/` 下的 `test-results`、`reports`、各 GameTest XML 與 `libs` 整份複製進去，不只是該次 gate 的產出。所以 `Corridor`、`Select` 段的 `gate-m7-runtime-*/result-build/` 會帶著前一段 `Main` 留下的 M7 JUnit XML 與兩個 JAR，JUnit gate（`M6JUnit`、`M7ScaleRuntime`、`Windows`）的 `result-build/` 也會帶著更早的 GameTest XML。M7 段的判定只讀該段 OutputRoot 的 `raw/` 與 `inputs.json`；判讀 CI artifact 或寫驅動時，要讀該段 OutputRoot 或 gate `scope.json` 指定的 XML，不要遞迴撿 `result-build/`、`prior-build/` 裡的檔案。不改程式的理由：目前的判定都不讀這些夾帶的檔案（M7 段讀自己的 `raw/`，`Fresh-Game` 先核 XML 是本次寫出，`M6JUnit` 讀的是本次 `test` 的 `test-results`），排除它們要動 `Copy-Build` 的共用呼叫點，風險比註明大。

### M7 GameTest 第五段 Passage（T6-1，使用者 2026-11-29「加第 5 段 Passage（建議）」「Ubuntu 跳過 Passage 段（建議）」）

T6 的 HOME 準備、B 膜與 canonical 原生傳送的 GameTest 都放在 `M7HomePassageGameTests`，獨立成第五段 `Passage`（第四段是 JUnit 的 `Scale`）。本節補充前面三節：段名核對、同 JVM 選取、證據、執行方式與 450 秒回報線的規則照舊，以下只列改變的部分。

- 分配：`Passage`＝`M7HomePassageGameTests`，只跑 GameTest。T6-1 commit A 先把它暫放在 `Select`，commit B 才建 `Passage` 段並從 `Select` 移出。M8 T12 起另有 `M7ExploreSourceGameTests`（「留在這裡」的收尾、退避、重做、封存與重試，6 案）：既有各段中，加了它之後離 450 秒最遠的是這一段。
- 案例全是 `_windows` batch（`m7_home_passage_<案>_windows`；M8 T12 起另有 `m7_home_explore_source_<案>_windows`），列在 `windows.gametest`；Ubuntu 在這一段沒有案例。
- 預期數字（T6-1 之後）：

  | 段 | Windows JUnit | Windows GameTest | Ubuntu JUnit | Ubuntu GameTest |
  |---|---|---|---|---|
  | `Main` | 69 | 36 | 69 | 35 |
  | `Corridor` | 0 | 37 | 0 | 13 |
  | `Select` | 0 | 28 | 0 | 6 |
  | `Passage` | 0 | 4 | 0 | 0（略過） |
  | `Scale`（不變） | 11 | 0 | 11 | 0 |

  T6-1 在 `portable.junit` 加 `M7HomeTransferTest` 5 案（兩平台），`Main` 的 JUnit 由 64 變成 69。四個 GameTest 段合計 Windows 105、Ubuntu 54。run-all 的 `SUMMARY` 行尾會是 `m7game=Main:36,Corridor:37,Select:28,Passage:4`（段名與案數都從清單算出，`run-all.ps1` 沒有改）。
- Ubuntu 略過沒有本平台案例的段（`m7-ci-gametest.ps1`）：
  - 規則：只有 `-Platform Ubuntu`，而且 `Get-M7GameSegment` 唯一的錯因是本段在本平台沒有案例（`M7_GAME_SEGMENT_EMPTY`）時，才略過本段。略過時只輸出一行 `M7_SEGMENT_PLATFORM_SKIP segment=<段> platform=Ubuntu reason=本平台沒有本段類別的案例 HEAD=<SHA>` 並結束，不啟動 Gradle，也不讀 root（判定函式 `Get-M7PlatformSkip`）。
  - Windows 一律不略過：Windows 上段為空仍是 `M7_GAME_SEGMENT_EMPTY`，段不在清單仍是 `M7_SEGMENT_UNKNOWN`。清單本身的其他錯誤（格式、重複、漏列）在 Ubuntu 也照原錯因丟出。
  - `-PlatformSkipOnly`：只判定、不執行也不驗證。可略過時輸出上面那行，否則輸出 `M7_SEGMENT_PLATFORM_REQUIRED segment=<段> platform=<平台> HEAD=<SHA>`，兩種都 exit 0。`Scale` 不接受這個參數（`M7_PLATFORM_SKIP_FORM`）。
- CI（`m7-validation`）：
  - 在選門段的兩個 step 之後，新增「執行 M7 Passage 段 GameTest」（`-Segment Passage -OutputRoot .superpowers/m7-passage`，20 分）與「確認 M7 Passage 段精確集合與隔離」（`-VerifyOnly -SelfTest`，10 分）。兩者都是 `if: ${{ !cancelled() && matrix.platform == 'Windows' }}`，也就是只在 Windows 執行。
  - 證據 artifact `m7-passage-<平台>`（`if: ${{ always() && matrix.platform == 'Windows' }}`）。
  - 段名守門（「確認 M7 精確集合與隔離」開頭與最後一個 step）改成 `-cne 'Main,Corridor,Select,Passage'`。
  - 最後一個 step「確認 M7 各 GameTest 段都已執行」：段的 root 缺席時，先以 `-PlatformSkipOnly` 判定。輸出恰一行 `M7_SEGMENT_PLATFORM_SKIP` 時印出這一行並略過該段；否則照舊以 `M7_CI_SEGMENT_FINAL_PROOF：<段> root 缺席` 失敗。root 在的段照原本的方式重驗。
  - 所以 Ubuntu 略過 `Passage` 並留一行具名紀錄；Windows 上 `Passage` 的 root 缺席（刪掉它的 step）仍然失敗。
- SelfTest（`-VerifyOnly -SelfTest`）：
  - `segment-class-missing` 的改法：由「刪掉本段最後一個類別」改成「把它換成不存在的 `M7SelfTestPhantomGameTests`」。T6-1 當時只有一個類別的 `Passage` 這樣才不會先變成空段（M8 T12 起它的最後一個類別是 `M7ExploreSourceGameTests`），而以 `M7_GAME_SEGMENT_FORM` 拒絕。預期錯因 `M7_GAME_SEGMENT_CLASS_UNLISTED：<原最後一個類別>` 不變，多類別段的錯因也不變。
  - 每個 GameTest 段另加 5 例平台略過的負控：
    - `platform-skip-ubuntu-empty`：Ubuntu、本平台沒有本段案例，必須略過；
    - `platform-skip-windows-empty`：Windows 同樣情況，必須 `M7_GAME_SEGMENT_EMPTY`；
    - `platform-skip-ubuntu-with-cases`：Ubuntu 上有案例的段照常執行；
    - `platform-skip-ubuntu-unknown`：段不在清單，`M7_SEGMENT_UNKNOWN`；
    - `platform-skip-ubuntu-form`：段的類別清單為空，`M7_GAME_SEGMENT_FORM`。
  - 各 GameTest 段由 29 例變成 34 例；`Scale` 13 例不變。（M9 Step0b 起再多 7 例，變成 41 例，見「完整回歸跨本機午夜：改讀當次日誌」。）
- `ci-rule-check.ps1` 的 M7 fixture：`-M7Segment` 多 `Passage`，對應「確認 M7 Passage 段精確集合與隔離」。`Final` 的 fixture 照舊以 `-M7SegmentRoots` 給各段 root：少給 `Passage` 時，Windows 上的 step 原文以 `M7_CI_SEGMENT_FINAL_PROOF：Passage root 缺席` 拒絕。
- 450 秒回報線改為四段（`Main`、`Corridor`、`Select`、`Passage`）各自計算。

### M7 GameTest 第六段 HomeDoor（T6-4，使用者 2026-11-30「T6-4 起新案放第 6 段（建議）」）

T6-3 結束時 `Passage` 有 18 案，依 CI 快慢 runner 外推，T6 全部做完可能超過 450 秒回報線。使用者選把 T6-4 起的新案放進新的一段；段名 `HomeDoor` 與類別名 `M7HomeDoorGameTests` 是 controller 的決定。
`Passage` 段停在 T6-3 的 18 案，不搬（M8 T12 另加 6 案，見上一節）。本節只列和上一節不同的部分，其他規則（段名核對、同 JVM 選取、證據、Ubuntu 略過、SelfTest、450 秒回報線）照上一節。

- 分配：`HomeDoor`＝`M7HomeDoorGameTests`，只跑 GameTest。T6-4 的 test commit 先把它暫放在 `Passage`，CI commit 才建 `HomeDoor` 段並從 `Passage` 移出（比照 T6-1 的 commit A／B）。T6-5、T6-6 的新案也放這個類別。
- 案例全是 `_windows` batch（`m7_home_door_<案>_windows`），列在 `windows.gametest`；Ubuntu 在這一段沒有案例，由最後一個 step 以 `M7_SEGMENT_PLATFORM_SKIP` 具名略過（規則已通用，`m7-ci-gametest.ps1` 的邏輯沒有改）。
- 預期數字（T6-4 之後）：

  | 段 | Windows JUnit | Windows GameTest | Ubuntu JUnit | Ubuntu GameTest |
  |---|---|---|---|---|
  | `Main` | 77 | 36 | 77 | 35 |
  | `Corridor` | 0 | 37 | 0 | 13 |
  | `Select` | 0 | 28 | 0 | 6 |
  | `Passage` | 0 | 18 | 0 | 0（略過） |
  | `HomeDoor` | 0 | 8 | 0 | 0（略過） |
  | `Scale`（不變） | 11 | 0 | 11 | 0 |

  T6-2～T6-4 在 `portable.junit` 加了 `M7HomePassageDecisionTest` 的案例（T6-4 加 3 案），`Main` 的 JUnit 是 77。五個 GameTest 段合計 Windows 127、Ubuntu 54。
- CI（`m7-validation`）：
  - 在 Passage 段的兩個 step 之後，新增「執行 M7 HomeDoor 段 GameTest」（`-Segment HomeDoor -OutputRoot .superpowers/m7-homedoor`，20 分）與「確認 M7 HomeDoor 段精確集合與隔離」（`-VerifyOnly -SelfTest`，10 分），兩者都只在 Windows 執行（`if: ${{ !cancelled() && matrix.platform == 'Windows' }}`）。
  - 證據 artifact `m7-homedoor-<平台>`（`if: ${{ always() && matrix.platform == 'Windows' }}`）。
  - 段名守門（「確認 M7 精確集合與隔離」開頭與最後一個 step）改成 `-cne 'Main,Corridor,Select,Passage,HomeDoor'`。
- `ci-rule-check.ps1` 的 M7 fixture：`-M7Segment` 多 `HomeDoor`，對應「確認 M7 HomeDoor 段精確集合與隔離」。少給 `HomeDoor` 的 root 時，`Final` 以 `M7_CI_SEGMENT_FINAL_PROOF：HomeDoor root 缺席` 拒絕。
- 450 秒回報線改為五段（`Main`、`Corridor`、`Select`、`Passage`、`HomeDoor`）各自計算。T6 結案時的實測（`ef9f885`）：本機完整 run-all `run-all-dae1fcf8…` 的 step 秒數 Main 165.3、Corridor 108.7、Select 103.8、Passage 94.3、HomeDoor 128.2（Scale 48.3）；CI 46409488251 的 Windows 執行 step Main 384、Corridor 311、Select 320、Passage 237、HomeDoor 332（Scale 197）秒，最高的 Main 是回報線的約 85%。

### M7 GameTest 第七段 Entry、第八段 EntryTrip（T7-1，使用者 2026-12-01「拆成兩段（建議）」）

T7 的 B 正式入口（供電協調的 B 分支、重試記號、B 收尾 latch）與端到端回歸，依 tickLimit 校準推算會讓任何一個既有段超過 450 秒回報線（T7 設計稿 9.3）。使用者選拆成兩段：短案放 `Entry`、端到端長案放 `EntryTrip`；類別名 `M7HomeEntryGameTests`（plan :370）與 `M7HomeEntryTripGameTests`（controller 定案）。本節只列和上一節不同的部分，其他規則（段名核對、同 JVM 選取、證據、Ubuntu 略過、SelfTest、450 秒回報線）照上一節。

- 分配：`Entry`＝`M7HomeEntryGameTests`、`EntryTrip`＝`M7HomeEntryTripGameTests`，只跑 GameTest。M8 T11 起 `EntryTrip` 另有 `M7ExploreSealGameTests`（一般門列的封存、重試與解除，8 案，batch 是 `m7_home_explore_seal_<案>_windows`）：這一段最短，放 `ExploreTrip` 會接近 450 秒。T7-1 的 test commit 先把兩個類別暫放在 `Passage`，CI commit 才一次建兩段並從 `Passage` 移出（比照 T6-1、T6-4 的 commit A／B）。T7-2 的新案加進 `Entry`，T7-3 依設計稿 9.2 分配；之後不再改接線。
- batch：`Entry` 是 `m7_home_entry_<案>_windows`，`EntryTrip` 是 `m7_home_entrytrip_<案>_windows`；M8 T11 起 `EntryTrip` 另有 `m7_home_explore_seal_<案>_windows`（`M7ExploreSealGameTests`）。這些前綴都以 `m7_home` 開頭。案例全是 `_windows`，列在 `windows.gametest`；Ubuntu 在這兩段沒有案例，由最後一個 step 以 `M7_SEGMENT_PLATFORM_SKIP` 具名略過（規則已通用，`m7-ci-gametest.ps1` 的邏輯沒有改）。
- 兩段的案以 testmod 的 opt-in 鉤子（`mixin/M7EntryCoordinatorMixin`）依 B 端點登記開放協調器的 B 分支（`M7HomeProbe.enableEntry`）；沒有登記的 B（其他段的既有案）啟動一律回 REJECTED、斷電取消一律回 false，行為與 T6 相同。
- 預期數字（T7-4 之後；括號是 T7-1 之後）：

  | 段 | Windows JUnit | Windows GameTest | Ubuntu JUnit | Ubuntu GameTest |
  |---|---|---|---|---|
  | `Main` | 96（89） | 36 | 96（89） | 35 |
  | `Corridor` | 0 | 37 | 0 | 13 |
  | `Select` | 0 | 28 | 0 | 6 |
  | `Passage` | 0 | 18 | 0 | 0（略過） |
  | `HomeDoor` | 0 | 23 | 0 | 0（略過） |
  | `Entry` | 0 | 15（8） | 0 | 0（略過） |
  | `EntryTrip` | 0 | 6（2） | 0 | 0（略過） |
  | `Scale`（不變） | 11 | 0 | 11 | 0 |

  T7-1 在 `portable.junit` 加 `M7EntryCoordinatorTest` 12 案，`Main` 的 JUnit 是 89，七個 GameTest 段合計 Windows 152、Ubuntu 54。T7-2 加 `M7HomeFeedbackTest` 7 案（`Main` 的 JUnit 96）與 `Entry` 5 案；T7-3 加 `Entry` 1 案（`formal_projection_checkpoint_unavailable_has_no_side_effects`）與 `EntryTrip` 4 案（`root_stop_unlocks_only_after_checkpoint`、`formal_a_and_b_reload_independently`、`entry_join_startup_and_stop_never_start_new_sid`、`entry_owned_door_and_unmanned_closure_and_seal_release`；`formal_projection_trip_uses_real_controls` 延伸到全程，併入原計畫的 `second_projection_reentry_creates_no_origin`）。七個 GameTest 段合計 Windows 162、Ubuntu 54。T7-4 Step 0 加 `Entry` 1 案（`select_write_failure_warns_and_keeps_unselected`：選門的 checked 寫出失敗時記 WARN、提示 select_failed、列保持未選定），七個 GameTest 段合計 Windows 163、Ubuntu 54。

  M8 T6 起從投影艙出發不再檢查原艙（M8 spec 第 2 節），移除只測 START_CHECK 的 3 案：`Corridor` 36（少 `start_check_released_on_reload_and_timeout`）、`Entry` 22（少 `entry_start_check_rejection_waits_for_reclose`、`entry_start_check_timeout_and_reload_wait_for_retrigger`，加 `M7ExploreDepartureGameTests` 9 案，batch 是 `m7_home_explore_<案>_windows`），七段合計 Windows 169、Ubuntu 54。`Main` 的 JUnit 加 `M7ExploreEndpointClassifyTest` 3 案。

  M8 T7 起投影走廊發佈候選（M8 spec 第 4 節）：加 `M7ExploreCorridorGameTests` 6 案，先暫放 `Entry`（28），七段合計 Windows 175、Ubuntu 54；`Main` 的 JUnit 加 `M7ExploreCandidateTest` 6 案。`Select` 的 `home_corridor_walls_never_produce_candidates` 改名 `home_door_never_candidate_other_doors_are`，案數不變。
- CI（`m7-validation`）：
  - 在 HomeDoor 段的兩個 step 之後，依序新增「執行 M7 Entry 段 GameTest」（`-Segment Entry -OutputRoot .superpowers/m7-entry`，20 分）、「確認 M7 Entry 段精確集合與隔離」（`-VerifyOnly -SelfTest`，10 分）、「執行 M7 EntryTrip 段 GameTest」（`-Segment EntryTrip -OutputRoot .superpowers/m7-entrytrip`，20 分）與「確認 M7 EntryTrip 段精確集合與隔離」（10 分），四者都只在 Windows 執行（`if: ${{ !cancelled() && matrix.platform == 'Windows' }}`）。
  - 證據 artifact `m7-entry-<平台>`、`m7-entrytrip-<平台>`（`if: ${{ always() && matrix.platform == 'Windows' }}`）。
  - 段名守門（「確認 M7 精確集合與隔離」開頭與最後一個 step）改成 `-cne 'Main,Corridor,Select,Passage,HomeDoor,Entry,EntryTrip'`。
- `ci-rule-check.ps1` 的 M7 fixture：`-M7Segment` 多 `Entry`、`EntryTrip`，分別對應「確認 M7 Entry 段精確集合與隔離」「確認 M7 EntryTrip 段精確集合與隔離」。少給其中一段的 root 時，`Final` 以 `M7_CI_SEGMENT_FINAL_PROOF：<段名> root 缺席` 拒絕。
- 450 秒回報線改為七段各自計算。T7 結束時的推算（設計稿 9.3，以 tickLimit 校準）：`Entry` CI 約 334 秒、`EntryTrip` 約 313 秒；第一次 CI 就核實測。

### M8 GameTest 段 ExploreSelect（M8 T7，使用者 2026-12-07「加三段（建議）」）

投影走廊的候選與選門（`M7ExploreCorridorGameTests`）自成一段。本節只列和上一節不同的部分，其他規則照「M7 GameTest 第七段 Entry、第八段 EntryTrip」。

- 分配：T7 的 production commit 先把類別暫放在 `Entry`（28 案），CI commit 才建段並移入：`Entry` 22、`ExploreSelect` 6，八段合計 Windows 175、Ubuntu 54。T8 的選門案直接加進這一段（16 案，`ExploreSelect` 22），八段合計 Windows 191、Ubuntu 54；`Main` 的 JUnit 加 `M7HomeFeedbackTest` 1 案。T9 的收尾案（`M7ExploreDoorGameTests` 7 案）先暫放在這一段（29），建 `ExploreDoor` 段之後移出，合計 Windows 198、Ubuntu 54；`Main` 的 JUnit 加 `M7ExploreCloseDecisionTest` 5 案。
- batch 是 `m7_home_explore_<案>_windows`，全部列在 `windows.gametest`；Ubuntu 由最後一個 step 以 `M7_SEGMENT_PLATFORM_SKIP` 具名略過。
- CI（`m7-validation`）：在 EntryTrip 段的兩個 step 之後加「執行 M7 ExploreSelect 段 GameTest」（`.superpowers/m7-exploreselect`，20 分）與「確認 M7 ExploreSelect 段精確集合與隔離」（10 分），artifact 是 `m7-exploreselect-<平台>`；兩處段名守門都加上 `ExploreSelect`。
- `ci-rule-check.ps1` 的 `-M7Segment` 多 `ExploreSelect`。少給它的 root 時，`Final` 以 `M7_CI_SEGMENT_FINAL_PROOF：ExploreSelect root 缺席` 拒絕。
- 450 秒回報線改為八段各自計算。

### M8 GameTest 段 ExploreDoor（M8 T9，使用者 2026-12-07「加三段（建議）」）

一般門列的當站門與收尾（`M7ExploreDoorGameTests`）自成一段；其他規則照上一節。

- 分配：T9 的 production commit 先把類別暫放在 `ExploreSelect`（29 案），CI commit 才建段並移入：`ExploreSelect` 22、`ExploreDoor` 7，九段合計 Windows 198、Ubuntu 54。T10 的當站門案（8 案）直接加進這一段，完整旅程與投影寫入未確認（`M7ExploreTripGameTests` 5 案）先暫放在這一段（20），建 `ExploreTrip` 段之後移出（15），合計 Windows 211、Ubuntu 54；`Main` 的 JUnit 加 `M7ExplorePassageDecisionTest` 5 案。T12 的 SOURCE 案放 `Passage`。
- 一般門列由 `M7ExploreFixture` 以正式的 journal 入口與邊造出，不經走廊。T9 的收尾案，HomePassage 不推進；T10 的當站門案登記 SID 讓 HomePassage 推進，所以每案都物化一個目的宇宙，物化之後由測試先同步生成預載範圍的地形。只有 `home_selected_row_dead_root_closes_root_destroyed` 真的出發並點 HOME 門。
- CI（`m7-validation`）：在 ExploreSelect 段的兩個 step 之後加「執行 M7 ExploreDoor 段 GameTest」（`.superpowers/m7-exploredoor`，20 分）與「確認 M7 ExploreDoor 段精確集合與隔離」（10 分），artifact 是 `m7-exploredoor-<平台>`；兩處段名守門都加上 `ExploreDoor`。
- `ci-rule-check.ps1` 的 `-M7Segment` 多 `ExploreDoor`。少給它的 root 時，`Final` 以 `M7_CI_SEGMENT_FINAL_PROOF：ExploreDoor root 缺席` 拒絕。
- 450 秒回報線改為九段各自計算。

### M8 GameTest 段 ExploreTrip（M8 T10，使用者 2026-12-07「加三段（建議）」）

從投影艙前往另一個宇宙的完整旅程，以及投影寫入未確認時的收斂（`M7ExploreTripGameTests`）自成一段；其他規則照上兩節。

- 分配：T10 的 production commit 先把類別暫放在 `ExploreDoor`（20 案），CI commit 才建段並移入：`ExploreDoor` 15、`ExploreTrip` 5，十段合計 Windows 211、Ubuntu 54。之後的完整旅程案加進這一段：T11 加同艙一次一趟與旅程中原艙拆除 4 案（`ExploreTrip` 9），封存的 8 案放 `EntryTrip`（14），合計 Windows 223、Ubuntu 54；`Main` 的 JUnit 加 4。T12 的「留在這裡」6 案放 `Passage`（24），合計 Windows 229、Ubuntu 54；`Main` 的 JUnit 再加 4（Step 0 的 1 案、SOURCE 的 3 案）。T12A 的投影艙第一次出現 1 案加進這一段（`ExploreTrip` 10），合計 Windows 230、Ubuntu 54；`Main` 的 JUnit 再加 2（`M7ExploreArrivalTest`）。
- 三個完整旅程案的出發、選門、返還、塌縮、準備、開通道與跨越都由真實的流程推進。`b_to_new_c_full_trip` 等通道自然到期（1200 tick）。另外兩案與 `ExploreDoor` 的當站門案一樣，從 fixture 的 COLLAPSING 開始。
- CI（`m7-validation`）：在 ExploreDoor 段的兩個 step 之後加「執行 M7 ExploreTrip 段 GameTest」（`.superpowers/m7-exploretrip`，20 分）與「確認 M7 ExploreTrip 段精確集合與隔離」（10 分），artifact 是 `m7-exploretrip-<平台>`；兩處段名守門都加上 `ExploreTrip`。
- `ci-rule-check.ps1` 的 `-M7Segment` 多 `ExploreTrip`。少給它的 root 時，`Final` 以 `M7_CI_SEGMENT_FINAL_PROOF：ExploreTrip root 缺席` 拒絕。
- 450 秒回報線改為十段各自計算。

### M9 GameTest 段 ExploreEntry（M9 T8，使用者第 32 題選項 1）

從投影艙出發、Dead Chamber、`/reload` 失敗之後出發、未選定時回當站，以及 M9 的投影艙出發被拒提示（`M7ExploreDepartureGameTests`）由 `Entry` 移出，自成一段；其他規則照上三節。

- 分配：T8 的 production commit 先把投影艙出發被拒的 8 案加在 `Entry`（`M7ExploreDepartureGameTests` 10 → 18，`Entry` 25 → 33），CI commit 才建段並移出：`Entry` 15（只剩 `M7HomeEntryGameTests`）、`ExploreEntry` 18，十一段合計 Windows 243、Ubuntu 54（`windows.gametest` 182 → 190，`portable.gametest` 53 不變）。
- batch：既有 10 案是 `m7_home_explore_<案>_windows`，T8 的 8 案是 `m7_home_m9_projection_reject_<案>_windows`；都以 `m7_home` 開頭、全是 `_windows`，Ubuntu 在這一段沒有案例，由最後一個 step 以 `M7_SEGMENT_PLATFORM_SKIP` 具名略過。
- CI（`m7-validation`）：在 ExploreTrip 段的兩個 step 之後加「執行 M7 ExploreEntry 段 GameTest」（`.superpowers/m7-exploreentry`，20 分）與「確認 M7 ExploreEntry 段精確集合與隔離」（10 分），artifact 是 `m7-exploreentry-<平台>`；兩處段名守門都加上 `ExploreEntry`。同一筆把 `m7-validation` 的 job `timeout-minutes` 90 → 150（使用者第 32 題選項 1：M9 加四段之後估 97～110 分；回報線約 120 分）。每個執行 step 20 分、驗證 step 10 分的上限不變。
- `ci-rule-check.ps1` 的 `-M7Segment` 多 `ExploreEntry`。少給它的 root 時，`Final` 以 `M7_CI_SEGMENT_FINAL_PROOF：ExploreEntry root 缺席` 拒絕。
- 450 秒回報線改為十一段各自計算（plan 6.2 估 `Entry` 約 266 秒、`ExploreEntry` 約 307 秒）。重型 job 依使用者 2026-12-11 的輕量裁示只在 `main`、tag 與手動 dispatch 跑。

### M9 GameTest 段 PrepareWait（M9 T9，使用者第 32 題選項 1）

一般門列與 HOME 列準備的等待提示（`M7PrepareWaitGameTests`，spec 2.5、V07）自成一段；其他規則照上四節。舊列的等待提示在 M5 run（`M5UniversePassageGameTests` 的 `m5_universe_m9_wait_*`、`m5_universe_m9_no_wait_prompt_while_ready_paused`）。

- 分配：T9 的 test commit 先把新類別暫放 `Passage`，CI commit 才建段並移出：`Passage` 24（不變）、`PrepareWait` 9，十二段合計 Windows 252、Ubuntu 54（`windows.gametest` 190 → 199，`portable.gametest` 53 不變）。T12 再加一般門列 TAKEOVER 一案。
- batch：都是 `m7_home_m9_<general|home>_…_windows`，以 `m7_home` 開頭、全是 `_windows`，Ubuntu 在這一段沒有案例，由最後一個 step 以 `M7_SEGMENT_PLATFORM_SKIP` 具名略過。
- CI（`m7-validation`）：在 ExploreEntry 段的兩個 step 之後加「執行 M7 PrepareWait 段 GameTest」（`.superpowers/m7-preparewait`，20 分）與「確認 M7 PrepareWait 段精確集合與隔離」（10 分），artifact 是 `m7-preparewait-<平台>`；兩處段名守門都加上 `PrepareWait`。job 上限（150 分）與每個 step 的上限不變。
- `ci-rule-check.ps1` 的 `-M7Segment` 多 `PrepareWait`。少給它的 root 時，`Final` 以 `M7_CI_SEGMENT_FINAL_PROOF：PrepareWait root 缺席` 拒絕。
- 測試接點：段開始的 server tick 以反射讀 production 的 `CollapseService.Track.prepare.since`（舊列）與 `HomePassage.Row.prepareSince`（一般門列、HOME 列），只讀（`M9PrepareWaitSupport`）。HOME 列 ROOT 一案要跑過 6000 ticks（本機約 70 秒）。450 秒回報線（plan 6.2 估 `PrepareWait` 約 340 秒，含 T12 的一案）。

### M9 GameTest 段 PrepareTimeout（M9 T11，使用者第 32 題選項 1）

一般門列準備的 5 分鐘逾時（`M7PrepareTimeoutGameTests`，spec 2.2～2.4、2.6、V05、V06（一般門列））自成一段；其他規則照上五節。舊列的逾時在 M5 run（`M5UniversePassageGameTests` 的 `m5_universe_m9_old_*`）。

- 分配：T11 的 test commit 先把新類別暫放 `PrepareWait`，CI commit 才建段並移出：`PrepareWait` 9（不變）、`PrepareTimeout` 7，十三段合計 Windows 259、Ubuntu 54（`windows.gametest` 199 → 206，`portable.gametest` 53 不變）。
- batch：都是 `m7_home_m9_general_…_windows`，以 `m7_home` 開頭、全是 `_windows`，Ubuntu 在這一段沒有案例，由最後一個 step 以 `M7_SEGMENT_PLATFORM_SKIP` 具名略過。
- CI（`m7-validation`）：在 PrepareWait 段的兩個 step 之後加「執行 M7 PrepareTimeout 段 GameTest」（`.superpowers/m7-preparetimeout`，20 分）與「確認 M7 PrepareTimeout 段精確集合與隔離」（10 分），artifact 是 `m7-preparetimeout-<平台>`；兩處段名守門都加上 `PrepareTimeout`。job 上限（150 分）與每個 step 的上限不變。
- `ci-rule-check.ps1` 的 `-M7Segment` 多 `PrepareTimeout`。少給它的 root 時，`Final` 以 `M7_CI_SEGMENT_FINAL_PROOF：PrepareTimeout root 缺席` 拒絕。
- 450 秒回報線（plan 6.2 估 `PrepareTimeout` 約 210 秒；多出的第七案約 22 秒）。
- M9 T12 Step 0（T11 規格 M-2）：加 `m7_home_m9_general_timeout_backoff_participant_close_cancels_windows`（V06 (1)「參與者關門仍會取消」的直接斷言），`PrepareTimeout` 7 → 8，`windows.gametest` 206 → 207。

### M9 GameTest 段 SealRelease（M9 T13，使用者第 32 題選項 1）

永久封存的解除、原地重建，以及接管之後的門權威與開服提醒（`M7SealReleaseGameTests`；M7 v1.6 D、M9 T5 的 V25、M9 T13 的 V16）由 `Corridor` 整個類別移出，自成一段；其他規則照上六節。

- 分配：T13 的 test commit 把 V16 的 3 案加在 `M7SealReleaseGameTests`（`Corridor` 38 → 41），CI commit 才建段並移出：`Corridor` 28（Windows；Ubuntu 6）、`SealRelease` 13（Windows；Ubuntu 7），十四段合計 Windows 266、Ubuntu 54（`windows.gametest` 210 → 213，`portable.gametest` 53 不變）。
- batch：既有的 7 案 portable（`m7_home_seal_release_*`），M9 的 6 案是 `_windows`（T5 的 `m7_home_m9_home_seal_release_converts_busy_windows`、`m7_home_m9_stale_off_sealed_not_converted_windows`、既有 `m7_home_seal_release_rebuilt_prepare_windows` 與 T13 的 3 案）。這一段兩個平台都有案例，Ubuntu 照跑（不經 `M7_SEGMENT_PLATFORM_SKIP`）。
- CI（`m7-validation`）：在 PrepareTimeout 段的兩個 step 之後加「執行 M7 SealRelease 段 GameTest」（`.superpowers/m7-sealrelease`，20 分）與「確認 M7 SealRelease 段精確集合與隔離」（10 分），兩者都只有 `!cancelled()`、不限 Windows；artifact 是 `m7-sealrelease-<平台>`，`always()`、兩個平台都上傳；兩處段名守門都加上 `SealRelease`。job 上限（150 分）與每個 step 的上限不變。
- `ci-rule-check.ps1` 的 `-M7Segment` 多 `SealRelease`。少給它的 root 時，`Final` 以 `M7_CI_SEGMENT_FINAL_PROOF：SealRelease root 缺席` 拒絕。
- 450 秒回報線（plan 6.2 估 `SealRelease` 約 210 秒）；本機秒數見 M9 SDD `t13/verify.md`。

### M7 idle 卡住時的執行緒快照（使用者 2026-11-25「讓 CI 卡住時自動留快照（建議）」）

CI 45569149943（`238ade6`）的 Windows 走廊段卡住超過 90 秒、被 idle 守門結束時沒有執行緒快照，查不到根因。現在 `gates.ps1 -Mode M7Runtime` 的 `Invoke-Gradle` 在 idle 判定成立、送 `stop` 之前，先呼叫 `Save-M7IdleThreadDumps`。總時限 600 秒、idle 90 秒與判定成立後的 60 秒 grace 都沒有改。快照之後、寫 `stop` 之前再判一次 Gradle 是否已退出（T5-5 Step 0，快照審查 M-1）：快照期間已自行退出就不寫 `stop`，`execution.json` 的 `stdinStop` 照實記 `false`，判定仍是 FAIL、reason 不變。

- 對象只限 `$m7Handles` 中 `Get-OwnedIdentity` 相符（`java.exe`、命令列含本次的 `-Dquantumchamber.m7game.nonce=<nonce>`、啟動時間相同）且還沒退出的 JVM。沒有相符的 JVM 時不取快照，只寫 `m7-jstack-skipped.json`，`reason` 是 `NO_OWNED_JVM_OBSERVED` 或 `NO_MATCHED_LIVE_OWNED_JVM`。
- 每個對象取兩次，開始時間相隔約 10 秒，寫在該次 gate 的 `execution/`：`m7-jstack-<pid>-1.txt`、`m7-jstack-<pid>-2.txt`（工具 stdout 的原始位元組）與一份 `m7-jstack.json`（每次的 pid、時間、工具路徑與來源、exit code、位元組數、SHA-256、stderr 與 `status`）。CI 的 `m7-validation-<平台>`、`m7-corridor-<平台>`、`m7-select-<平台>` artifact 本來就以 `if: always()` 上傳整個 OutputRoot，所以 `build.yml` 沒有改。
- 工具依序是目標 JVM 執行檔同一個 `bin` 的 `jstack.exe -l <pid>`、`jcmd.exe <pid> Thread.print -l`，兩者都沒有才用 `JAVA_HOME/bin` 的同兩者。每次呼叫最多 12 秒（也不超過剩餘預算），逾時只結束自己啟動的工具程序（再等最多 3 秒）；總預算 30 秒，用完就不再啟動新的呼叫。一般約 11～13 秒，最壞約 37 秒（另加 CIM 查詢時間；Kill 之後工具沒有及時退出時，讀 stdout／stderr 各再等最多 2 秒），都在 60 秒 grace 之內。
- 找不到工具、啟動失敗、逾時、exit code 不是 0、對象已退出，都只記在 `m7-jstack.json` 的 `status`（`TOOL_NOT_FOUND`、`START_FAILED`、`TIMEOUT`、`EXIT_NONZERO`、`TARGET_GONE` 等），不丟出：gate 的判定與 `M6_PHASE_DEADLINE_EXCEEDED reason=idle` 的失敗訊息不變，FAIL 不會變成 PASS。
- 不取快照的情況：`reason=total`、`M7Runtime` 以外的模式（包括 `M7ScaleRuntime` 與 M6），以及 Ubuntu（直接呼叫 Gradle，不經 `Invoke-Gradle`）。grace 從判定成立起算，快照會把送 stop 往後延（一般約 11～13 秒），server 在 stop 之後可用來退出的時間跟著變短；本來來得及在 grace 內退出、現在來不及時，失敗訊息的結尾會從「已安全退出但逾時仍FAIL」變成「grace後尚未退出」，兩者都是 FAIL、reason 都是 idle。

### run-all 與 CI 接線（T4 B2b-3）

run-all 新 step `m7-home-native`（在 `m6-native` 之後）：

- 以 `-EvidenceRoot <run root>` 一次跑完整 86 列（M8 T14 起；M8 T13 起到 M8 T14 之前是 78 列；T7-4 起到 M8 T13 之前是 65 列；T6-7a 起到 T7-4 之前是 64 列；T5-5 起到 T6-7a 之前是 57 列；T4B 起到 T5-5 之前是 47 列，那時本機約 27～30 分鐘，47 列×約 38 秒）。transfer 7 列本機實測整族約 248～250 秒（`65b999d`，見上方「transfer 族（T6-7a）」）。corridor 10 列本機實測每列約 35～37 秒、合計約 6 分鐘（`c6e26e1` focused r3／r4：358 秒），整步依此推算約 33～36 分鐘；完整 run-all 實測（`run-all-a366fc3e…`，`eedf2fc`）整步 1930.9 秒（約 32 分鐘），原生 summary 的 `totalSeconds` 1926.9 秒，57 列每列 30.7～37.1 秒，corridor 10 列合計 353.7 秒；64 列的完整 run-all 實測（`run-all-dae1fcf8…`，`ef9f885`）整步 2178.7 秒（約 36 分鐘），原生 summary 的 `totalSeconds` 2174.3 秒，64 列每列 31.0～39.8 秒，corridor 10 列合計 356.0 秒、transfer 7 列合計 246.7 秒。run root 內必須恰好一份 `m7-home-run-<12 hex>.json`（`M7_HOME_RUNALL_SUMMARY`）。
- 再以 `-VerifySummary <那一份> -ExpectedHead <run-all 開始時的 HEAD> -RequireComplete -SelfTest` 驗證，輸出必須恰好一行 `M7_HOME_VERIFIED_COMPLETE PASS rows=86 phases=172 … selection=all HEAD=<同一個 HEAD>`（`M7_HOME_RUNALL_NOT_COMPLETE`；M8 T14 起；M8 T13 起到 M8 T14 之前是 rows=78 phases=156；T7-4 起到 M8 T13 之前是 65／130；T6-7a 起到 T7-4 之前是 64／128；T4B 之前是 46／92，T4B 起到 T5-5 之前是 47／94，T5-5 起到 T6-7a 之前是 57／114）。分片 summary 會被 `-RequireComplete` 以 `M7_HOME_NOT_COMPLETE` 拒絕，不能冒充完整。
- `summary` step 另外唯讀重驗同一份 summary（T4 B2b-4，B2b3-M2，`Get-M7HomeNativeProof`）：run root 內恰一份、`-VerifySummary … -ExpectedHead <HEAD> -RequireComplete`（不再跑負控）、輸出恰一行 86 列的 `M7_HOME_VERIFIED_COMPLETE PASS`，重驗前後 SHA-256 相同、head／86 列／172 phase 相符（M8 T14 起；M8 T13 起到 M8 T14 之前是 78 列／156 phase；T7-4 起到 M8 T13 之前是 65／130；T6-7a 起到 T7-4 之前是 64／128）；結果寫進 `summary.json` 的 `m7HomeNative`（`summary`、`sha256`、`rows`、`phases`、`status=COMPLETE`、`verify`），`SUMMARY` 行最後加 `m7native=COMPLETE:86`（M8 T14 起；M8 T13 起到 M8 T14 之前是 `COMPLETE:78`；T7-4 起到 M8 T13 之前是 `COMPLETE:65`；T6-7a 起到 T7-4 之前是 `COMPLETE:64`；T4B 之前是 46／92、`COMPLETE:46`；T4B 起到 T5-5 之前是 47／94、`COMPLETE:47`；T5-5 起到 T6-7a 之前是 57／114、`COMPLETE:57`）。跳過或刪掉 `m7-home-native` step 時，summary step 以 `M7_HOME_RUNALL_SUMMARY` 失敗。其他 step 與 `summary.json` 既有欄位沒有改。
- `summary` step 的 M4 recovery `readback-fault` 分支另外直接核 `pending-stopped.json` 的 `stopSaveCalls≥1` 與 `universeUnchanged=true`（B2b1-M4，與 `m4-recovery-probe.ps1` 對齊）。

CI（`.github/workflows/build.yml`）新增兩個 job，其他 job 不變：

- `m7-home-native`（windows-latest，matrix 六片，`fail-fast: false`；T5-5 之前是四片，T5-5 起到 T6-7a 之前是五片）：`ordinary`、`sealed`、`passable` 各以 `-DoorState` 跑 13 列；`restart-receipt` 依序以 `-Family restart`、`-Family receipt`、`-Family entry`、`-Family explore-trip` 跑 4＋4＋1＋8 列（M8 T14 起加 explore-trip；T7-4 起加 entry；T4B 之前是 3＋4）；`corridor`（T5-5）依序以 `-Family corridor`、`-Family explore` 跑 10＋13 列（M8 T13 起加 explore，使用者 2026-12-07 Q3「併入既有分片（建議）」；之前只有 corridor 10 列）；`transfer`（T6-7a）以 `-Family transfer` 跑 7 列。每次 runner 輸出的 `M7_HOME_SUMMARY=` 恰一行，路徑依序寫進 `build/m7-home-native/<shard>.txt`。驗證 step 對每一份跑 `-VerifySummary -ExpectedHead $GITHUB_SHA -SelfTest`，輸出必須恰為該選擇的 `M7_HOME_VERIFIED_SHARD PASS … selection=doorState:<門態>|family:<族> HEAD=$GITHUB_SHA`（單份驗證對分片也是 exit 0，所以不只看 exit code）。artifact `m7-home-native-<shard>`：清單、summary、phase 證據（`.superpowers/verification/m7-home-*/**`）、各 root 的 `preservation.json`、`server.properties`、`world/data/**`。
- `m7-home-native-aggregate`（`needs: m7-home-native`，windows-latest）：以 `merge-multiple` 把六片 artifact 下載回 workspace 根目錄。summary 內記的是絕對路徑，所以彙總也必須在 windows-latest（workspace 路徑與分片 job 相同）；先核六個清單恰為 `corridor,ordinary,passable,restart-receipt,sealed,transfer`、合計 10 份 summary（M8 T14 起；restart-receipt 片有 restart、receipt、entry、explore-trip 四份，corridor 片有 corridor、explore 兩份；T7-4 起到 M8 T13 之前是 8 份）、每份 summary 引用的 `preservation.json` 與 phase receipt 都已下載（`M7_HOME_CI_AGGREGATE_*`），再跑 `-VerifyAggregate … -ExpectedHead $GITHUB_SHA -SelfTest`，輸出必須恰為 `M7_HOME_AGGREGATE_COMPLETE PASS combination=doorState summaries=10 rows=86 phases=172 … HEAD=$GITHUB_SHA`（M8 T14 起；M8 T13 起到 M8 T14 之前是 summaries=9 rows=78；T7-4 起到 M8 T13 之前是 `summaries=8 rows=65 phases=130`；T6-7a 起到 T7-4 之前是 `summaries=7 rows=64 phases=128`；T4B 之前是 46／92；T4B 起到 T5-5 之前是四片、`summaries=5 rows=47 phases=94`；T5-5 起到 T6-7a 之前是五片、`summaries=6 rows=57 phases=114`）。結果另存 artifact `m7-home-aggregate`。
- runner 環境比對（T4 B2b-4，B2b3-M3）：每片在執行 step 之前，以「記錄 Windows M7 原生分片 runner 環境」step 寫 `build/m7-home-native/<shard>.runner.json`（`shard`、`workspace`＝`GITHUB_WORKSPACE` 的絕對路徑、`imageOS`、`imageVersion`），隨分片 artifact 上傳。彙總 step 先記下自己的值，逐片比對：缺記錄或 shard 不符 `M7_HOME_CI_AGGREGATE_RUNNER`、workspace 不同 `M7_HOME_CI_AGGREGATE_WORKSPACE`、`ImageOS` 不同 `M7_HOME_CI_AGGREGATE_IMAGE`，訊息附兩邊的 workspace 與 image；同一個 image 只有 `ImageVersion` 不同時只記一行 `M7_HOME_CI_AGGREGATE_IMAGE_VERSION_DIFFERS`、不失敗（不影響路徑）。這些比對排在清單檔名檢查之後（runner 記錄要靠清單的檔名才找得到）、summary 數與原件存在檢查之前（`.github/workflows/build.yml` 彙總 step），所以路徑不同時以具名錯因失敗，不會看起來像原件沒上傳。彙總 step 的主體包在 `try/catch` 裡：任何錯誤都先把訊息、error record、例外與 script stack 附加到上傳的 `build/m7-home-native-aggregate.log`（`M7_HOME_CI_AGGREGATE_FAIL …`），再原樣丟出；原本的判定沒有改。
- timeout：分片 job 90 分鐘、執行 step 60 分鐘、驗證 10 分鐘；彙總 job 30 分鐘。依據：本機門態分片 450～572 秒、restart 約 103 秒、receipt 約 130 秒；同 runner 上 M6 原生鏈本機約 8 分鐘、CI job 24～31 分鐘（約 3～3.9 倍），M7 JUnit 約 3～3.5 倍，估門態分片在 CI 約 30～40 分鐘（含第一個 phase 的冷編譯）。T5-5 的 `corridor` 片沿用同一組上限（job 90 分、執行 step 60 分、驗證 10 分），沒有另設；依本機實測每列約 36 秒，比照既有原生分片本機與 CI 的比例（本機 close 列約 38 秒／列，CI 45767504067 約 57～98 秒／列，約 1.5～2.6 倍），估 corridor 片在 CI 約 54～94 秒／列、合計約 9～16 分鐘。CI 46173905988（`eedf2fc`）實測：corridor 片的執行 step 818 秒（約 13.6 分鐘，step 的起訖時間差）；同一 run 的門態三片 826（ordinary）、1255（sealed）、873（passable）秒，restart-receipt 795 秒，都在執行 step 60 分之內。T6-7a 的 `transfer` 片同樣沿用這組上限、沒有另設；本機整族約 250 秒，以 CI 46360219486／46375510512 的 corridor 片（1223／1207 秒）對本機 corridor（359.6 秒）的比值外推約 832～851 秒（T6 設計稿 9.5 原估 CI 約 730～960 秒）。實測：CI 46400986320（`65b999d`）的 transfer 片執行 step 538 秒；CI 46409488251（`ef9f885`）709 秒，同一 run 的門態三片 1220（ordinary）、1252（sealed）、753（passable）秒，restart-receipt 767 秒，corridor 1192 秒，都在執行 step 60 分之內。M8 T13 的 explore 族併入 `corridor` 片，同樣沿用這組上限、沒有另設：corridor 片既有的 step 實測（快的 runner 約 820 秒、慢的最高 1243 秒），加上 explore 13 列（本機估約 780 秒）乘 CI／本機比值約 1.55～2.35，外推約 34～51 分鐘，本機 explore 偏慢（約 920 秒）時最高約 57 分鐘（SDD `t13/prep.md` 第 4 節），仍在執行 step 60 分之內。M8 T13 實測：本機 explore 族 457.7 秒；CI 的 corridor 片實測記在 M8 note 的 T13 結案節。
- 這些 step 目前沒有 `ci-rule-check.ps1` 的 fixture；T4 B2b-3 以 SDD 內一次性的 harness 逐字抽出 step 原文實跑驗證（見 SDD `t4b2b3-report.md`）。

## 完整回歸的交付檢查（M8 T1，`m8-accept-check.ps1`）

`run-all.ps1` 自己核對各 gate 的數字，但不知道這一片該有幾列原生鏈、幾個負控、哪些 GameTest 段。每個 production task 的完整回歸之後，以該 task 的預期值跑一次：

```powershell
pwsh -NoProfile -File scripts/verification/m8-accept-check.ps1 -RunRoot <RUN_ROOT> -Rows 86 -Phases 172 -NegCount 826 `
    -M7Game 'Main:36,Corridor:36,Select:28,Passage:24,HomeDoor:23,Entry:23,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10' -RecoveryPhases 25 -CollapsePhases 69 -JUnit <JUnit 總數>
```

- 只讀 `<RUN_ROOT>/console.log`，不重跑 gate、不改檔案。上面的值是 M8 T14 的預期（含 explore-trip 族 8 列，見「explore-trip 族」）；之後的 task 改列數、段或案例時，照該 task 的門檻給新值。`-JUnit` 可省略，省略時不核對 `junit=`。
- `-ExpectedHead <完整 SHA>` 可省略（M8 T2）；給了就要求 START、`END ALL` 與原生驗證行的 HEAD 都等於它，誤給別的 pin 的 root 時以 `start.head`、`endAll.line`、`native.head` 失敗。
- 核對的項目：
  - `console`：`console.log` 存在而且不是空的；
  - `endAll.count`、`endAll.line`：恰一行 `END ALL`，是最後一行，內容是 `END ALL exit=0 HEAD=<START 行的 SHA>`；
  - `summary.count`、`summary.recovery`、`summary.m5collapse`、`summary.m7native`（`COMPLETE:<Rows>`）、`summary.m7game`、`summary.junit`：恰一行 `SUMMARY`，欄位逐字相符；
  - `native.count`、`native.rows`、`native.phases`、`native.negativeChecks`、`native.head`：恰一行 `M7_HOME_VERIFIED_COMPLETE PASS`（`m7-home-native` step 以 `-SelfTest` 驗證時印出），數字與 HEAD 相符。`m7native=` 只有列數，所以 phase 數與負控數看這一行。
- 輸出：每個項目一行 `ACCEPT_ITEM <OK|FAIL> <項目> expected=… actual=…`。全部相符時最後一行是 `ACCEPT_FAILS=0`、exit 0；否則是 `ACCEPT_FAILS=<n> <項目,…>`、exit 1。run-all 中途失敗（沒有 `SUMMARY` 或 `END ALL`）或 root 不對時，也以具名項目失敗，不會因為讀不到而通過。
- 舊值負控：同一個 root 換成上一片的值，必須恰以對應的項目失敗。例如 `-Rows 64 -Phases 128 -NegCount 607`（M7 T6 的值）是 `ACCEPT_FAILS=4 summary.m7native,native.rows,native.phases,native.negativeChecks`。

## M9 T4：門板拼圖與 Controller 燈號（預期數字與測試接點）

M9 plan Task 4（spec 5.2、5.3、[D-14]～[D-18]；V18～V21）。外觀維護寫入（門板 `panel`、Controller `lamp`）集中在 `ChamberPowerCoordinator`（燈號唯一寫入點 `writeLamp`、投影分支的外觀維護 `maintainProjectionAppearance`）、`WorldChamberDoorAdapter`（整面門切換之後補拼板）與 `ProjectionWriter`（門目標帶位置、Controller 只比方塊與 `FACING`）。位置公式與 chamber 端的寫入旗標在 `DoorPanels`，燈號對照在 `ChamberLamp`。

- 預期數字（T4 之後；以實測為準，實測不同時結案報告寫明差異）：
  - default GameTest：166 → 172（`M1ChamberGameTests` 加 6 案：`m9_unregistered_toggle_assembles_cross`、`m9_registered_origin_panels_after_refresh`、`m9_corridor_doors_and_entrance_keep_panel_zero`、`m9_origin_lamp_sequence_to_armed`、`m9_lamp_flags_do_not_pulse_observer`、`m9_lamp_change_completes_reconciliation_same_refresh`；每案一個 batch，batch 名稱等於方法名稱）。
  - M5 GameTest：60 → 64（`M5UniverseProjectionGameTests` 加 `m9_first_write_panels`、`m9_m8_projection_repair_with_pause`、`m9_lamp_change_then_repair_writes_zero`；`M5UniversePassageGameTests` 加 `m9_origin_lamp_passage`；batch 是 `m5_universe_m9_<方法名稱去掉 m9_>`，各自 catalog 增量 1）。
  - M7 `Entry` 段：23 → 25（`M7HomeEntryGameTests` 加 `m9_projection_lamp_dead_and_unverified`、`m9_projection_lamp_sealed_occupied`，batch `m7_home_m9_<案>_windows`，只在 Windows；`m7-inventory.json` 的 `windows.gametest` 178 → 180）。Windows 的 M7 GameTest 合計 231 → 233（`portable.gametest` 53 不變）。
  - JUnit：加 `M9DoorPanelFormulaTest`（2）、`M9LampMappingTest`（2），`M9AppearanceWriteGuardTest` 加 2（`lampOnlyAtLampWritePoint`、`appearanceWritesUseChamberFlags`），共 +6；不進 M7 inventory（plan [P-2]）。
  - accept-check：`-Rows 86 -Phases 172 -NegCount 826 -M7Game 'Main:36,Corridor:36,Select:28,Passage:24,HomeDoor:23,Entry:25,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10' -RecoveryPhases 25 -CollapsePhases 69 -JUnit <實測>`。M7 原生列不變（86 列、172 phase），M5 collapse 不變（69 phase）。
- 測試接點（plan [P-4]，只在 testmod）：
  - `M9TestHooks.pauseProjectionAppearance(context, world, controllerPos, hooks)`：暫停協調器對這座投影（世界＋投影 Controller 位置）的外觀維護（T4 是門板拼圖，T5 起另含外殼轉換與燈條；燈號照寫）。`ProjectionAppearancePauseMixin`（登記在 `src/testmod/resources/quantumchamber-test.mixins.json`）在 `ChamberPowerCoordinator.maintainProjectionAppearance` 的 HEAD 依它取消，`require=1`、`allow=1`。安裝規則比照 `M5GameTestSupport.installHook`：先在 hooks 登記恢復，再登記 TestListener（tickLimit 逾時也恢復，記 `M9_TEST_HOOK_RESIDUE` WARN），最後才暫停；同一座投影已暫停時丟出、不覆蓋。
  - `M5GameTestSupport.expectedPanel(frame, x, y)`：test 自己由世界座標推得的門板位置（不讀 production 的 `DoorPanels`）。`panelMismatches`、`panelsNot`、`lamp` 是對應的讀取 helper。
  - 既有測試的精確替換（spec 第 13 節）：`M5GameTestSupport.projectionTarget` 的門格帶 `expectedPanel`、`projectionMismatches` 的 Controller 只比方塊與 `FACING`；`M7HomePassageSupport.chamberSnapshot` 先經 `M5GameTestSupport.withoutAppearance`（Controller 的 `lamp`、bulkhead 的 `panel`、合金的 `strip` 設成預設值，只這三個屬性、只這三種方塊）；`M5UniverseProjectionGameTests` 的 `staleControllerHasAnIdentity` 改用 `sameIgnoringAppearance`。三個屬性的值另由 V19、V20 的具名斷言核對。
- 原始碼守門的共用工具在 `src/test/java/dev/quantumchamber/testsupport/SourceGuards.java`（T4 Step 0，審查 T1 Q-M7）：`MembraneStateTest`、`M9AppearanceWriteGuardTest`、`M9BlockSettingsTest` 共用 repo 根目錄、原始碼清單、寫入 receiver、方法範圍；T4 另加 `blankComments`（註解換成等長空白，位置不變）與 `calls`（方法呼叫的參數）。

### M9 T4：M5 GameTest 步驟與本機 `Fresh-Game` 的上限改 35 分（使用者 2026-12-10 第 33 題）

使用者第 33 題選「CI 與本機都改成 35 分（建議）」（M9 note 第十二次；選項說明：只改兩個數字，一席審查；任一邊超過約 1600 秒先停下問使用者）。M9 預估新增約 40 個 M5 GameTest，重新估算後這一步一般約 935～1005 秒、慢的 runner 約 1290～1390 秒（plan 6.2；題目寫約 1290），慢的情況會超過原本的 20 分。

- CI：`.github/workflows/build.yml` 的 `windows-native`「Windows 原生 M5 GameTest」step 的 `timeout-minutes` 20 → 35（2100 秒）。job 的 90 分與其他 step 不變。
- 本機：`gates.ps1` 的 `Fresh-Game` 交給 `Invoke-Gradle` 的總時限 1200 → 2100 秒。這是同一個字面值，給經 `Fresh-Game` 的五個 mode：`Full`、`GameTest`（default）、`Legacy`、`M4NormalGameTest`、`M5GameTest`（它們的 scope 都不是 `m6`，所以一起變）；`M6GameTest` 的 180 秒不變。非 M6 時沒有 idle 檢查（照舊）。共用值一起改是 plan 採用時 controller 的決定，已告知使用者（plan 1.5）。
- 回報線：本機任一 `Fresh-Game` 步驟、CI 的 M5 GameTest 步驟超過約 1600 秒（35 分的約 75%），先停下報使用者；再改上限是放寬時限，要先問使用者。
- 生效時點：CI 的 35 分從本 commit 的同 SHA CI 起生效；本機的 2100 秒從本 commit 之後第一次跑 `Fresh-Game` 起生效（預計 M9 T5）。T4 在本 commit 之前跑的完整回歸以 1200 秒跑。

## M9 T5：外殼合金轉換（預期數字與測試接點）

M9 plan Task 5（spec 6.1.3、6.1.5、6.1.6、[D-32]～[D-35]；V24～V26）。外殼的目標與轉換寫入在 `ShellTargets`（燈條格 local (2,6,0)、(4,6,0) `strip=true`，其餘合金 `strip=false`；只換基岩、只改 `strip` 不對的合金，其他格不碰、不補）。原艙的轉換在 `ChamberPowerCoordinator` 原艙分支的身分核對與新登記之後、`reconcile` 之前（條件 (4a) presence NONE 而且 power state OFF 或 POWERED；(4b) 與 M7 v1.6 D 解除相同的即時條件：實際電位 LOW、已停用、只剩永久封存），投影的轉換在投影分支的 `maintainProjectionAppearance`（與拼板一起，可由 testmod 暫停）；`ProjectionWriter` 的外殼目標改成 `ShellTargets.target`。轉換寫了格時記一則 INFO（原艙「艙體 <UUID> 的外殼轉成自適應合金：寫入 N 格」、投影「投影艙的外殼轉成自適應合金：寫入 N 格」），例外只記 WARN、不擋協調。

- 預期數字（T5 之後；以實測為準，實測不同時結案報告寫明差異）：
  - default GameTest：172 → 177（`M1ChamberGameTests` 加 5 案：`m9_bedrock_origin_converts_on_registration`、`m9_alloy_origin_gets_strips_on_registration`、`m9_mixed_shell_valid_and_completed_next_refresh`、`m9_unregistered_and_incomplete_not_converted`、`m9_active_trip_not_converted_and_no_observer_pulse`；batch 名稱等於方法名稱）。
  - M5 GameTest：64 → 71（`M5UniverseProjectionGameTests` 加 7 案：`m9_collapse_presence_not_converted`、`m9_old_seal_release_converts_same_refresh`（這兩案 catalog 增量 0）、`m9_first_write_is_alloy_with_strips`、`m9_strip_cell_restored_by_repair`、`m9_coordinator_converts_loaded_complete_only`、`m9_old_bedrock_projection_repair_with_pause`、`m9_old_bedrock_projection_without_pause`（這五案 catalog 增量 1）；batch 是 `m5_universe_m9_<方法名稱去掉 m9_>`）。
  - M7 `Corridor` 段：36 → 38（`M7SealReleaseGameTests` 加 `m9_home_seal_release_converts_busy`、`m9_stale_off_sealed_not_converted`，batch `m7_home_m9_<案>_windows`，只在 Windows；`m7-inventory.json` 的 `windows.gametest` 180 → 182）。Windows 的 M7 GameTest 合計 233 → 235（`portable.gametest` 53 不變）。
  - JUnit：`M9StructureJudgmentTest` 加 `stripTargetsAreTheTwoControllerNeighbours`（+1）；`M9AppearanceWriteGuardTest#appearanceWritesUseChamberFlags` 加外殼轉換的寫入點與 `strip` 的寫入守門（案數不變）。不進 M7 inventory（plan [P-2]）。
  - accept-check：`-Rows 86 -Phases 172 -NegCount 826 -M7Game 'Main:36,Corridor:38,Select:28,Passage:24,HomeDoor:23,Entry:25,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10' -RecoveryPhases 25 -CollapsePhases 69 -JUnit <實測>`。M7 原生列不變（86 列、172 phase），M5 collapse 不變（69 phase）。
- 測試接點與 fixture（只在 testmod）：
  - `ChamberGameTestBuilder`、`M5GameTestSupport.buildBunkerChamber`、`M5CollapseFixture.placeChamber` 與各 probe 的蓋艙 fixture 改用自適應合金（spec 第 13 節的精確替換；結構判定兩種都接受）。驗轉換的案例以 `ChamberGameTestBuilder.buildWithShell`／`buildForSessionWithShell` 指定基岩；T4 檔 `M7HomeClosurePhases` 照舊以基岩蓋 A（不改，以 `m7-home-probe.ps1 -DoorState ordinary` 實跑確認）。
  - `M5GameTestSupport` 的外殼 helper（test 自己由 local 座標推得，不讀 `ShellTargets`）：`shellCell`、`alloyTarget`、`shellMismatches`、`bedrockShellCells`、`revertShell`／`reverted`、`legacyShell`／`legacyKept`（四格基岩含燈條格 (4,6,0)、燈條格 (2,6,0) 改成一般合金）、`bedrockShell`（192 格基岩）。`projectionTarget` 的外殼格改成 `alloyTarget`。T6A 起（見下方「M9 T6A」節）：`stripCell`、`expectedStripCells`、`stripCells` 換成 `decoration`／`decorationFacing`、`expectedDecorationCells`、`decorationCells`，`alloyTarget` 多一個外向參數；T5 的案名與案數不變（default 5、M5 7、Corridor 2），斷言由「燈條恰兩格」改成「逐格等於裝飾表」。
  - `M9TestHooks.pauseProjectionAppearance` 與 `ProjectionAppearancePauseMixin` 不變：外殼轉換在 `maintainProjectionAppearance` 裡，暫停一併涵蓋（`m9_old_bedrock_projection_repair_with_pause` 的 `pausedRefreshKeepsBedrockShell` 是直接證據）。
  - 斷言的精確替換：原艙外殼改斷言「外殼格（基岩或合金）」（`WorldChamberBlockView.cellAt`；`M1ChamberGameTests`、`M11PersistenceProbe`、`M12PersistenceProbe`）；投影外殼改斷言合金（`M5UniverseProjectionGameTests`、`M5CollapseWindows`、`M5CollapseRevisitChains`）；磁碟證據的方塊名常數 `M5CollapseFixture.BEDROCK` 改成 `ADAPTIVE_ALLOY`（`quantumchamber:adaptive_alloy`）。
  - `M2PersistenceProbe`、`M11PersistenceProbe`、`M12PersistenceProbe` 沒有任何 gate 執行（推論，T1 盤點 I-05）：照 spec 改，只以編譯與審查驗證，列 M9 note 的技術債表。

## M9 T6：生存取得（預期數字與測試接點）

M9 plan Task 6（spec 6.1.2、6.1.4、6.1.7、6.1.8 與 v1.3 勘誤 E-1、[D-36]～[D-40]、[D-43]、[D-44]；V27～V32）。三種方塊硬度 25、`requiresTool()`、掉落改由掉落表（`data/quantumchamber/loot_table/blocks/`），加入 `minecraft:mineable/pickaxe`、`minecraft:needs_iron_tool`（T1 已有 `wither_immune`、`dragon_immune`）；3 個有序配方與 3 個隱藏的配方書進度。生存挖掘的定義與閘門在 `SurvivalMining`：維度閘門（三種方塊的 `calcBlockBreakingDelta`，平行宇宙與走廊回 0）、開始挖（`ChamberMaintenanceInteraction.attack` 的 server 分支，在非法封包 guard 之後）、挖完（`PlayerBlockBreakEvents.BEFORE`；已登記原艙的控制器在這裡經 `dismantleOrigin` 生存拆除、依 `canHarvest` 掉落後回 false）；放置閘門（三種方塊的 `getPlacementState`，非原版維度回 null，所有遊戲模式）。client 分支只經純函式 `ChamberMaintenanceInteraction.clientAttack`（非創造、非旁觀一律 PASS）。提示 `message.quantumchamber.m9.place_refused`、`mine_refused`、`mine_refused_projection`（`M9Feedback`）。

- 預期數字（T6 之後；以實測為準，實測不同時結案報告寫明差異）：
  - default GameTest：177 → 186（`M1ChamberGameTests` 加 9 案：`m9_unregistered_blocks_drop`、`m9_powered_unreconciled_or_redstone_refused`、`m9_idle_origin_shell_drops_then_a0r`、`m9_survival_dismantle_controller`、`m9_repower_during_mining_refused_by_before`、`m9_wither_and_tnt_cannot_duplicate`、`m9_recipes_craft_spec_counts`、`m9_recipe_book_unlocks_on_shard_and_alloy`、`m9_blocks_mine_back_with_correct_tool`；batch 名稱等於方法名稱）。
  - M5 GameTest：71 → 76（`M5UniverseProjectionGameTests` 加 5 案：`m9_other_end_trip_blocks_mining_and_dismantle`（catalog 增量 0）、`m9_dismantle_makes_projection_dead_and_a9_minable`、`m9_universe_blocks_unminable`、`m9_place_refused_survival`、`m9_place_refused_creative`（這四案 catalog 增量 1）；batch 是 `m5_universe_m9_<方法名稱去掉 m9_>`）。
  - M7 各段不變（`Main` 36、`Entry` 25、`Corridor` 38；`M7HomeFeedbackTest` 只改前首碼清單，方法不變，inventory 不變）。
  - JUnit：新類別 `M9OriginShellConversionTest`（4，T6 Step 0）、`M9SurvivalMiningRuleTest`（3）、`M9ClientAttackTest`（3）、`M9RecipeResourceTest`（1）；`M9BlockSettingsTest` 加 `hardnessToolDrops`、`M9LangTest` 加 `survivalMessagesInBothLocales`（各 +1）；合計 +13。不進 M7 inventory（plan [P-2]）。
  - accept-check：`-M7Game` 與 T5 相同（`Main:36,Corridor:38,Select:28,Passage:24,HomeDoor:23,Entry:25,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10`）；`-Rows 86 -Phases 172 -NegCount 826 -RecoveryPhases 25 -CollapsePhases 69 -JUnit <實測>`。
- 測試的寫法（只在 testmod）：
  - fake 生存玩家用 `ConnectedGameTestPlayer`（讀得到 actionbar），手上鐵鎬（或石鎬）。開始挖用原生 `processBlockBreakingAction(START_DESTROY_BLOCK)`（Fabric 在開頭觸發 `AttackBlockCallback`）；callback 的回傳值另以模組自己的 handler（default）或 `AttackBlockCallback.EVENT.invoker()`（M5 run）直接呼叫核對。挖完直接呼叫 `tryBreakBlock`：原版 `finishMining` 在進度足夠時呼叫的就是它，Fabric 的 BEFORE 注入在它的 `onBreak` 之前（javap、Fabric 原始碼）；這樣不必真的等鐵鎬挖約 6 秒。
  - 「同艙另一端有旅程」以 `SuperpositionSessionManager.claimProvisional`（暫占：撤銷 A 在記憶體裡的核對、presence BUSY、`permitsRemoval` 為假）造出；收尾 `cancelProvisional`。
  - V28 的走廊格是走廊世界（`SuperpositionWorld.KEY`）裡遠離走廊頁的一格（`(-50000, 64, -50000)`，授權寫入、強制載入那個 chunk）：閘門只看維度，結果與走廊頁的艙門相同。
  - V29 照 v1.3 勘誤 E-1：tag 成員、`WitherEntity.canDestroy`（1.21 Yarn 的 `public static boolean canDestroy(BlockState)`，以 `BlockTags.WITHER_IMMUNE` 判斷）、爆炸抗性、已登記有電的原艙旁引爆 TNT；不斷言直接呼叫 `World.breakBlock` 沒有掉落（勘誤節改列已知限制，README 的已知限制在 T15 加）。
  - M9 T6 Step 0（spec 第 13 節、plan [P-12]）：`M5GameTestSupport.hud` 與 `M7HomeEntryGameTests.hud` 的 `overlays` 濾掉 `message.quantumchamber.m9.` 開頭的 key（只濾這個前首碼），以精確清單或空集合斷言 actionbar 的既有案例不受 M9 提示影響；濾掉的 key 放在 `m9Overlays`，M9 的案例以它做具名斷言。`overlayKeys` 與 `M4CandidateDoorGameTests.messages` 不動（controller 的決定，T1 盤點 O-15、O-80～O-89）。

## M9 T6A：外殼依位置裝飾、能量柱、走廊牆改合金（預期數字與測試接點）

M9 plan Task 6A（spec 文末「修訂（2026-12-11，使用者第 37～40 題）」R-2～R-10，[D-45]～[D-49]；V24～V26、V33、V34）。合金以 `deco`（0～9）與 `facing`（水平四向）取代 `strip`（40 個狀態；三種方塊合計 584）；位置表與目標在 `ShellTargets.target(outward, x, y, z)`（58 個裝飾格、134 格一般合金），`needsConversion` 改成「基岩，或狀態不等於目標的合金」。原艙、投影（`ProjectionWriter`）與走廊入口艙（`SessionEntranceAllocator`）共用這一份；走廊頁（`CorridorGeometry.Builder`）是一般合金。能量柱在 `ChamberColumnPattern`（純函式：local (3,2..4,3)、每次 12 個 `DUST`、紫色、scale 2）與 `ChamberColumnEmitter`（`ChamberControllerBlock.scheduledTick` 在輝光之後呼叫；燈號 3、4，原艙與投影艙都有）。

- 預期數字（T6A 之後；以實測為準，實測不同時結案報告寫明差異）：
  - default GameTest：186 → 190（`M1ChamberGameTests` 加 `m9_alloy_origin_decorations_east`（Step 0 第 4 點：朝東）、`m9_column_origin_armed_emits_dust_column`、`m9_column_absent_for_other_lamps_and_unloaded`；`M2CorridorGameTests` 加 `m9_corridor_pages_alloy_entrance_decorated`（可信走廊的原生 checkpoint 只在 Windows，比照 `lateralGeometry`，其他平台略過）；batch 名稱等於方法名稱）。
  - M5 GameTest：76 → 79（`M5UniverseProjectionGameTests` 加 `m9_t5_alloy_projection_gets_decorations`、`m9_rotated_projection_decorations`（Step 0 第 4 點：朝西）、`m9_column_passage_and_projection`；三案 catalog 增量 1；batch 是 `m5_universe_m9_<方法名稱去掉 m9_>`）。
  - M7 各段不變（`Main` 36、`Corridor` 38、`ExploreTrip` 10；`M7HomeDoorLayoutTest`、`M7ExploreDoorLayoutTest` 只改逐格期望與 digest 的正規化，方法不變，inventory 不變）。
  - JUnit：新類別 `M9DecorationLayoutTest`（6，含由 `M9StructureJudgmentTest` 搬來的 `stripTargetsAreTheTwoControllerNeighbours`）、`M9ColumnPatternTest`（3）、`M9CorridorShellTest`（1）；`M9BlockStateResourceTest` 加 `decorationTemplatesPaintOnlyOneFace`（+1）、`alloyHasTwoStrips` 改名 `alloyHasFortyStates`；`M9StructureJudgmentTest` 搬走 1 案、`alloyMapsToShellCellRegardlessOfStrip` 改名 `…RegardlessOfDecoration`；合計 +10。不進 M7 inventory（plan [P-2]）。
- 測試接點（只在 testmod）：
  - `M5GameTestSupport` 的裝飾表 helper（test 自己由 local 座標與外向推得，不讀 `ShellTargets`）：`decoration`、`decorationFacing`、`alloyTarget(outward, x, y, z)`、`expectedDecorationCells`、`decorationCells`、`turnDecoration`（同 `deco`、`facing` 轉 90 度）、`plainAlloyShell`（T5 時期的投影：192 格一般合金）；能量柱：`columnCells`、`dustPackets`、`arrivalEffectLike`（`M7ExploreTripGameTests.particles()` 的辨認條件）、`dustInsideCells`。`withoutAppearance` 把合金的 `deco`、`facing` 設成預設。
  - `M7HomeDoorLayoutTest.canonical`、`M7ExploreDoorLayoutTest.describe` 把合金（任何 `deco`、`facing`）寫成 v1.3 的 `minecraft:bedrock{}`，digest 期望值不變；材質另由逐格測試與 `M9CorridorShellTest` 核對（spec 文末修訂 R-13）。
  - `m9_column_passage_and_projection` 的投影艙燈號：供電、同艙另一端有旅程時實測是 3（B5）；燈號 4（B6）要這一站自己的旅程提交 PASSAGE_READY，M5 run 造不出來，這一案以授權寫入改 Controller 的燈號、同一個 tick 直接呼叫 `ChamberColumnEmitter.emit`（emitter 只讀方塊的燈號）。
- 已知（spec 文末修訂 R-11）：T4 testmod 以基岩建的 A 轉成帶裝飾的合金之後是否仍過，由 Tier 3 的 `m7-home-probe` 確認（T6A 不跑原生探針）。

## M9 T8：出發被拒的提示（預期數字與測試接點）

M9 plan Task 8（spec 3.1～3.4、[D-7]、[D-27]；V09、V10）。`SuperpositionSessionManager` 在 `start`／`startHome` 回 REJECTED 的同一步把原因（`StartRejection` 五類）記在 `StartRejectionHandoff`，gateway 的 `consumeStartRejection` 讀一次；去重、同一 tick 的紀錄與送出在 `StartRejectionNotices`（供電協調器以 `observe` 包住 `start`，一次刷新沒有走到 `start` 時清除；`ChamberControllerBlock.onUse` 以 `controllerClicked` 決定要不要送艙體字句）。提示是 `message.quantumchamber.m9.start_rejected.*`（`M9Feedback`）。

- 預期數字（T8 之後；以實測為準）：
  - default GameTest：190 → 198（`M2CorridorGameTests` 加 8 案：`m9_reject_participant_busy`、`m9_reject_platform_unsupported`、`m9_reject_data_unavailable`、`m9_reject_corridor_full`、`m9_reject_journal_unavailable`、`m9_reject_controller_click_by_participant`、`m9_reject_controller_click_from_outside`、`m9_reject_prompts_are_read_only`；batch 名稱等於方法名稱；入場與原生 checkpoint 只在 Windows，其他平台略過）。
  - M7：`ExploreEntry` 18（`M7ExploreDepartureGameTests` 加 8 案，見上方「M9 GameTest 段 ExploreEntry」）、`Entry` 15；`windows.gametest` 182 → 190。
  - JUnit：新類別 `M9StartRejectionTest`（5）、`M9LangTest` 加 `startRejectedMessagesInBothLocales`（+1）；合計 +6。不進 M7 inventory（plan [P-2]）。
  - accept-check 的 `-M7Game` 從 T8 起是 `Main:36,Corridor:38,Select:28,Passage:24,HomeDoor:23,Entry:15,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10,ExploreEntry:18`（Tier 3 時以實測為準）。
- 測試接點（只在 testmod）：
  - 共用步驟 `M9StartRejectionSupport`：`Watch`（參與者的 `m9Overlays`、比較器 7、燈號 2、以反射唯讀協調器的去重紀錄）、`dedupe`（逐 tick 監看：199 ticks 內不送，第 199 tick 強制刷新仍不送，第 200 tick 強制刷新再送；每個 callback 只排下一個 tick）、`categoryChange`、`resolved`、`requireClickPrompts`。
  - 原因的造法：PARTICIPANT_BUSY 原艙照 H03 以真旅程（Z 艙兩人出發、乙斷線、Z 斷電 → RETURNING、甲被送回之後走進 A），投影艙以塌縮 fixture 佔用參與者；PLATFORM_UNSUPPORTED 用 `CheckpointPlatformFault`；DATA_UNAVAILABLE 用 discovery 的 checked 讀取失敗（`M5GameTestSupport.installCheckedReadFault`）；CORRIDOR_FULL 用 `M9TestHooks.fillCorridor`（`M9CorridorCapacityFaultMixin` 在 `reserveInitial`／`reserveHomeInitial` 開頭丟出與真實容量不足同型別的 ISE）；JOURNAL_UNAVAILABLE 用 journal flush 探針讓初始 ARMING 的寫出在開頭失敗（`M5GameTestSupport.FlushFault`）。
  - 只讀案以 `M9TestHooks.silenceStartRejectionPrompts`（`StartRejectionPromptSwitchMixin` 在 `StartRejectionNotices.send` 開頭取消）關掉送出，比較兩次的 `start` 回傳、比較器、燈號、journal、registry 與 runtime／走廊／票。

## M9 T10：舊列的準備逾時（預期數字與測試接點）

M9 plan Task 10（spec 2.2～2.4、2.6、[D-1]～[D-3]、[D-29]；V01、V04、V06）。上限是 `PrepareTimeout.LIMIT_TICKS`＝6000 server ticks（`limitTicks()` 是唯一讀上限的入口）；判斷、取消的 per-SID 退避（200→12000，獨立於 `Track.backoff`）、寫出結果不明之後的收斂都在 `LegacyPrepareTimeout`，`CollapseService` 只在推導確認仍在 PREPARE 之後、推進之前呼叫 `advance`。取消是 checked 終局 `TerminalOrigin.PREPARE_TIMED_OUT`（判定同 `PREPARE_DOOR_CLOSED`，不寫入任何檔案）；成立之後上鎖（M7 v1.6 A 上鎖事件 5）→ 釋放 → `OPEN_AFTER_TERMINAL`（一般開門）→ 刷新 Controller → 對在線參與者送 `message.quantumchamber.m9.prepare_timed_out`。log：每段一則 WARN「PREPARE 逾時：…」、取消沒有完成的 WARN「塌縮流程的準備逾時的取消沒有完成（狀態）…」（同 SID、同原因一則）、INFO「PREPARE 逾時，這一趟已取消」、「準備逾時的取消收斂成移除…」、「準備逾時的取消沒有成立，已收斂回 COLLAPSING…」。

- 預期數字（T10 之後；以實測為準）：
  - M5 GameTest：84 → 92（`M5UniversePassageGameTests` 加 8 案：`m5_universe_m9_old_prepare_timeout_cancels`（V04）、`m5_universe_m9_old_timeout_cancel_restored_retries_bounded`、`m5_universe_m9_old_timeout_backoff_participant_close_cancels`（V06 (1)）、`m5_universe_m9_old_timeout_vs_close_participant_first`（(2a)）、`m5_universe_m9_old_timeout_vs_close_timeout_first`（(2b)）、`m5_universe_m9_old_power_loss_restarts_segment`（(3)）、`m5_universe_m9_old_timeout_rollforward_halts_tick`（(4)）、`m5_universe_m9_old_timeout_converged_removal_latches`（(5)）；batch 名稱等於方法名稱，各自 catalog 增量 1）。V04 與 (2b) 在 Windows 上以新 SID 出發，新 session 以正式 LOW 返還收尾（其他平台原生 checkpoint 的預檢拒絕入場，改斷言比較器離開 3）。
  - default GameTest、M7 各段不變。
  - JUnit：新類別 `M9PrepareTimeoutTest`（4）、`M9LegacyPrepareTimeoutTest`（3）；`SessionRecoverySchema4Test` 加 `prepareTimedOutAcceptsExactlyLikePrepareDoorClosed`、`M9LangTest` 加 `prepareTimedOutMessageInBothLocales`（各 +1）；合計 +9。不進 M7 inventory（plan [P-2]）。
- 測試接點（只在 testmod，plan [P-4]）：
  - 上限：`M9TestHooks.overridePrepareTimeoutLimit(context, hooks, initial)` 回傳 `Limit`（`set` 隨時改值，`restore` 恢復），`PrepareTimeoutLimitMixin` 在 `PrepareTimeout.limitTicks()` 的 HEAD 依它回覆寫的值（`require=1`、`allow=1`）。恢復規則比照 T8 的開關（hooks 釋放或 TestListener）。測試以「到期的 server tick − 段開始」設上限，控制到期的那一個 tick。
  - 同 tick 先後（V06 (2b)「逾時先」）：`M9TestHooks.afterCollapseTick(context, hooks, server, serverTick, action)`，`CollapseTickEndHookMixin` 在 `CollapseService.tick()` 的 TAIL 呼叫 `collapseTickEnded`；動作的例外由 hook 收下，下一個 callback 以 `rethrow` 交給 GameTest。
  - 共用步驟 `M9PrepareTimeoutSupport`：`held`（DORMANT NEW 收據的正式塌縮，RESOLVE 時裝 READY_HOLD 與上限覆寫）、`atServerTick`（排在某個 server tick 的 GameTest callback，早於那個 tick 的塌縮流程）、`afterCollapse`、`cancelled`（V04 的共同斷言）、`departedThenTeardown`、`QuarantineOnCancel`（取消的那次 journal flush 在寫出前把 session 隔離再受控失敗 → 終局回 QUARANTINED）、`removalLandedWhileQuarantined`（V06 (5)：以反射把隔離中的 session 從 flushed、checked authority、authority history 拿掉，模擬「移除已落盤」，H3 的收斂因此 checked 移除）。
  - V06 (4) 注入的是 QUARANTINED（寫出前 CAS 不符）；ROLL_FORWARD_PENDING 要在 flush 期間另有 roll-forward 寫入才會發生，兩者在 `LegacyPrepareTimeout.afterTerminate` 是同一個分支，由 JUnit `afterTerminateMapsEveryStatus` 核對。T11 Step 0 起 READY 的暫緩在到期那一刻不放開（以「那個 tick READY 暫緩的次數不變」鑑別停止推進），收斂回 COLLAPSING 之後在暫緩中直接斷言新的一段開始的 tick 晚於到期的 tick，再放開等 READY。
  - 注意（T11 Step 0，T10 規格 M-4）：`CollapseSuspendMixin`（`suspendCollapse`、`installStepPause`）讓舊列的推進暫停時，被暫停的 tick 不判斷逾時，但這一段的計時（`Prepare.since`）照走；在 PREPARE 中暫停超過 6000 ticks（或縮短後的上限）再放開，放開的那個 tick 就會逾時取消。符合 spec 2.2「PREPARE 段內一律計時」，之後的測試這樣用時要先把上限調大。
  - T11 Step 0（T10 品質 M-1～M-3）：`LegacyPrepareTimeout.afterTick` 逐筆隔離例外（`isolated`，一筆丟出不影響其他筆、也不往外丟，失敗的留到下一個 tick 重試，WARN「準備逾時的取消之後的逐筆處置（…）丟出例外…」依 SID 與原因去重）；「結果不明」的 SID 之後已不是 COLLAPSING 時不再當成逾時發起的取消（INFO 一則）；寫出結果不明的 WARN 改用自己的去重鍵（「塌縮流程的寫出結果不明的準備逾時的取消沒有完成…」，仍含「準備逾時的取消沒有完成」）。

## M9 T11：一般門列的準備逾時（預期數字與測試接點）

M9 plan Task 11（spec 2.2～2.4、2.6、[D-1]、[D-2]、[D-4]；V02 的決策部分、V05、V06（一般門列））。上限沿用 `PrepareTimeout.limitTicks()`；判斷、取消結果的分流（ENDED／ADVANCE／HALT）、每段一則逾時 WARN 在 `GeneralPrepareTimeout`（每個 `HomePassage` 一份），`HomePassage.generalCollapsing` 只在 `prepareStep` 之後、LEAVE 與 SEAL 之外的三步之前呼叫；取消自己的 per-SID 退避是 `HomePassage.Row.cancelBackoff`（獨立於決定 PAUSED 的 `backoff`）。結案唯一經 T4 檔 `HomeClosure` 的新入口 `onPrepareTimedOut`（guard 內核對 spec 2.3 第 2 點、mint `Close(PREPARE_TIMEOUT, observedAt, OPEN, PrepareTimedOut(observedAt))`、經既有 `latch`，checked 時當場經既有 `converge` 收尾）；`notifyClosed` 對未跨越的在線參與者送 `message.quantumchamber.m9.prepare_timed_out`（roll-forward 待確認的在確認之後補送）。PAUSED 期間到期、而當站權威已是會封存的失效時，這個 tick 不取消（退避期過後先封存；逾時的 CLOSE 要等 B 合法才收得完；T12 Step 0 起每段一則 INFO「一般門旅程 PREPARE 已逾時，但當站權威已是會封存的失效：不取消這一趟…」）。log：每段一則 WARN「PREPARE 逾時：一般門旅程…」（T12 Step 0 起字句中性：「接著嘗試取消這一趟…」）、INFO「PREPARE 逾時，這一趟已取消（一般門旅程；…」；latch 沒有 checked 時是 HomeClosure 既有的 WARN「回程結案尚未 checked（狀態）…」。

- 預期數字（T11 之後；以實測為準）：
  - M7：`PrepareTimeout` 7（`m7_home_m9_general_prepare_timeout_closes_windows`（V05）、`…_timeout_cancel_restored_retries_bounded_windows`（V06 (1)）、`…_timeout_vs_close_participant_first_windows`（(2a)）、`…_timeout_vs_close_timeout_first_windows`（(2b)）、`…_power_loss_restarts_segment_windows`（(3)）、`…_timeout_rollforward_halts_tick_windows`（(4)）、`…_timeout_vs_station_seal_windows`（spec 2.6「進入 SEALED 先於逾時」））；其他段不變。T12 Step 0 加 `…_timeout_backoff_participant_close_cancels_windows`（V06 (1) 的參與者關門，T11 規格 M-2），`PrepareTimeout` 8。
  - default、M5 GameTest 不變。
  - JUnit：新類別 `M9GeneralTimeoutDecisionTest`（3）、`M9GeneralPrepareTimeoutTest`（3）；`M9LegacyPrepareTimeoutTest` 加 `isolatedKeepsGoingAfterAFailure`（T11 Step 0）；合計 +7。不進 M7 inventory（plan [P-2]）。
  - accept-check 的 `-M7Game` 從 T11 起多 `PrepareTimeout:7`（Tier 3 時以實測為準）。
- 測試接點（只在 testmod）：
  - 上限與同 tick 先後沿用 T10 的 `M9TestHooks.overridePrepareTimeoutLimit`、`afterCollapseTick`（`HomePassage` 在 `CollapseService.tick` 內推進，`CollapseTickEndHookMixin` 同樣涵蓋一般門列）。
  - V06 (1)：一般門列的 latch 是 roll-forward，寫出失敗只會是 ROLL_FORWARD_PENDING，所以以 `M9TestHooks.rejectTimeoutLatch`（`HomeCloseLatchRejectMixin` 在 `SessionRecoveryState.latchHomeClose` 的 HEAD 回 REJECTED，只對指定 SID 的 `PREPARE_TIMEOUT`）造「寫入之前被拒」。
  - V06 (4)：既有的 journal flush 探針讓逾時結案的那一次寫出失敗，得到真的 ROLL_FORWARD_PENDING；同一刻放開目的世界 entity storage 的保留，照常推進的話那個 tick 會寫投影（鑑別停止推進）。
  - 排程：每個 callback 只排一筆，`atServerTick` 再執行時略過（原版 `GameTestState` 重排 hash map 時正在執行的那一筆可能再執行一次，T11 RED 實測過一次）。

## M9 T12：原地重建，新艙接管舊外殼（預期數字與測試接點）

M9 plan Task 12（spec 4.2～4.4、7.1、第 9 節的接管各列；V07 的 TAKEOVER、V13、V14、V15、V23、V26 末句）。`DestinationPreparer.project` 在讀到已確認的投影 ledger 之後、實體交叉檢查之前呼叫 `ProjectionTakeover.prepare`（第 0 步 site 對齊 → 同一位置其他艙的非 SUPERSEDED 紀錄 → `TakeoverJudgment` 判定 → `CollapseAuthorities.writeTakeover` → 確認後再對齊、重讀 `known`）。「（本艙, 宇宙）接管後還沒 checkpoint」的記號在 `CollapseAuthorities`（`takeoverUncheckpointed`；WRITTEN 或 WRITE_FAILED 時設，修復之後驗證寫 0 格時清，只在記憶體）。一般寫入的新 key 不得落在其他艙占用的位置（`ProjectionLedger.with` 丟 IAE、`writeProjection` 回 CORRUPT，plan [P-7]）。等待提示多一類 `message.quantumchamber.m9.prepare_wait.takeover`（`WaitReason.TAKEOVER_OLD_TRIP`；registry／journal 讀不到或舊艙有未確認寫入是 `TAKEOVER_UNCONFIRMED`，提示照舊 `prepare_wait.confirming`）。log：INFO「接管舊外殼：session=… 被接管的紀錄=…」、INFO「投影保護索引的 site 對齊：…」（換了快照時）、INFO「這次修復一格都沒有寫，但這座艙接管這個宇宙的舊外殼之後還沒有原生存檔 checkpoint…」；等待的字句「接管要等舊艙的旅程結束…」「接管要等確認舊艙的資料…」進 600 ticks WARN 與逾時 WARN。

- 預期數字（T12 之後；以實測為準）：
  - JUnit：新類別 `M9TakeoverJudgmentTest`（3）；`M9ProjectionLedgerSchemaTest` 加 `newKeyAtOccupiedSiteIsCorrupt`、`withRejectsNewKeyAtOccupiedSite`、`takeoverMarkFollowsTheTakeoverContentInCurrent`（+3）；`M9PrepareWaitTest`、`M9LangTest` 的表加接管（案數不變）；T12 Step 0 另加 2（`M9LegacyPrepareTimeoutTest`、`M9GeneralPrepareTimeoutTest` 各 1）。合計 1464 → 1472。
  - M5 GameTest：+12（`m5_universe_m9_takeover_*`，都在 `M5UniverseProjectionGameTests`），92 → 104。
  - M7：`PrepareWait` 10（+`m7_home_m9_general_wait_takeover_windows`）、`EntryTrip` 15（+`m7_home_m9_trapped_player_returns_home_after_takeover_windows`）、`ExploreTrip` 11（+`m7_home_m9_general_door_takeover_windows`）、`PrepareTimeout` 8（T12 Step 0）；`windows.gametest` 206 → 210，`portable.gametest` 53 不變。沒有新增 CI 段。
  - default GameTest 不變。
- 測試接點（只在 testmod）：
  - fixture `M9TakeoverFixture`：X 以 NEW 正式塌縮到 U，停在 COMPLETE、只有 PENDING＋Controller 在（checkpoint 探針讓第一次 checkpoint 失敗 → SEALED(PROJECTION_FAILED)）、只有 PENDING＋Controller 不在（`holdEntityStorage` 擋在第一次寫入之前）；終局 API 結束 X 的這一趟；斷電、協調到 OFF，以創造模式拆除的正式入口 `ChamberLifecycleService.dismantleOrigin` 拆 X；原地放 Controller、供電、協調器登記成 Y（`M7SealReleaseGameTests.rebuild`）。U 的 checkpoint 從一開始就由探針記下（`Stage.observe` 換觀察的 session）。
  - V14 (4)：`M9TestHooks.unhealthyTakeoverRegistry`／`TakeoverRegistryFaultMixin`（`@ModifyVariable` 在 `TakeoverJudgment.root` 的 HEAD 把 registry 換成 `loadError` 已設的一份）：只影響接管判定的這一次讀取，出發閘門（`sourceSignal`）讀到的 registry 照常，這一趟才會留在 PREPARE。
  - V14 (5)：`installCheckedReadFault(ProjectionLedger.FILE_NAME, 0, 1)` 讓接管寫入的讀回失敗一次（roll-forward）；Y 封存之後沒有準備在推動投影 ledger 的收斂，測試在等待條件裡呼叫正式的 `convergeIfNeeded`（比照 `M5UniverseHold.awaitConvergedThenComplete`）。
  - V23 (3)：M9 T12 起一般寫入的新 key 不能落在占用的位置，「Y 已有 PENDING、X 有 COMPLETE」的既有不唯一以 `M9TakeoverFixture.legacySharedSite` 直接放進記憶體中已確認的 ledger（比照 `M7ExploreFixture.mismatchStation`）。
  - M7 的 PrepareWait、ExploreTrip 兩案的 X 是不在 chamber registry 的 UUID（等同已拆除；ledger 與方塊以正式的寫入順序留下）；EntryTrip 一案真的拆除 X、原地重建 Y（NativeEntry 的拉桿掛在 Controller 上，拆除時掉落，重建之後掛回再扳）。

## M9 T13：接管之後的門權威、開服提醒與解除提示（預期數字與測試接點）

M9 plan Task 13（spec 4.5、4.7、4.8、[D-12]、[D-13]；V16）。投影外殼的擁有者＝保護索引在那個 Controller 位置唯一的紀錄的 chamber（`SiteOwnership`；索引退化、這個位置沒有或不只一筆紀錄時讀不到，維持既有行為）。只有擁有者的列對那座外殼有門權威：B 門的攔截（`OriginDoors.homeSessionAt`）、`HomePassage` 的門動作（`startupDoor`、`startupSealedDoor`、`sealedDoor`，以及經 `applyDoor` 的 PREPARE／PASSAGE 門）、`SuperpositionSessionManager.exploreTrip`；`localPresence` 本來就以 `entryChamber` 篩選，不改。開服時的提醒（舊列 `CollapseService.remindAtStartup`、HOME 與一般門列 `HomePassage.remindAtStartup`）在原艙已拆除（registry 健康而 DEAD，`SealReminder`，與接管判定共用 `TakeoverJudgment.root`）時改記 INFO「開服時的提醒：…仍是 SEALED(<原因>)；原艙已拆除，這筆永久封存紀錄只是保留的紀錄…」；仍登記或 registry 讀不到照舊 ERROR，帶新的 `CollapseService.PERMANENT_RELEASE_HINT`（spec 4.8：生存模式的拆法、「請用同一位置、同一朝向」「接管」，保留「解除佔地：」與「封存紀錄保留在 journal」）。log：列對外殼沒有門權威時每個 SID 一則 INFO「…的 Entry 外殼目前屬於另一座艙（原地重建的新艙已接管舊外殼）…不改門」。

- 預期數字（T13 之後；以實測為準）：
  - JUnit：新類別 `M9SiteOwnershipTest`（2）、`M9SealReminderTest`（2）；Step 0 在既有案內加子案（`M9TakeoverJudgmentTest`、`M9ProjectionLedgerSchemaTest`，案數不變）。合計 1472 → 1476。
  - default GameTest：198 → 199（Step 0 的 `m9_terminated_forgets_timeout_memory_only_after_release`）；開服提醒既有案 `permanently_sealed_sessions_at_startup_remind_the_admin_once` 改斷言 INFO（原艙是從未登記的 UUID，等同已拆除）。
  - M5 GameTest：104 不變（Step 0 只改既有兩案的斷言）。
  - M7：`M7SealReleaseGameTests` 加 3 案（`m7_home_m9_taken_over_door_authority_windows`、`m7_home_m9_destroyed_seal_reminder_is_info_windows`、`m7_home_m9_registered_seal_reminder_error_with_hint_windows`）；`windows.gametest` 210 → 213，`portable.gametest` 53 不變。段的分配見「M9 GameTest 段 SealRelease」。
- 測試接點（只在 testmod）：
  - V16 門權威一案：Y＝`M7HomePassageSupport.Dormant` 的艙、U＝它的投影艙。X 是從未登記的 UUID：同一位置的 X 的 COMPLETE 以 `M9TakeoverFixture.injectConfirmed` 放進記憶體中已確認的 ledger（既有不唯一），再以正式的 `CollapseAuthorities.writeTakeover` 接管（收尾以 `clearTakeoverMark` 清掉沒走 `project` 的接管記號）；X 的永久封存一般門列（Entry＝U）以 `M9TakeoverFixture.sealedGeneralRow` 經正式 journal 入口造（journal 一座艙只能有一列，參與者是不在線的隨機 UUID），重抽 SID 直到它在 `allFlushedSessions()` 的走訪順序排在 Y 的列之前。Y 的 HOME 旅程以 `blockRootFull` 留在 PREPARE；「模擬重啟」是 `restartAsNewInstance`（X 的列另以 `enableHomePassage` 交給 HomePassage）。同一個 tick 裡 X 若關了門、Y 的 PREPARE 門會在同一個 tick 套回膜，所以門的動作以 log（「開服之後第一次觀察到 B 載入」「B 門已套用進入 SEALED 的目標」）判斷，不只看門。
  - V16 開服提醒兩案：`M7HomeClosureGameTests.Projection`（只讀使用）。journal 一座艙只能有一列：已拆除案的舊列用另一座從未登記的 UUID，仍登記案先做 A 的舊列、以終局 API 移除之後再做 A 的 HOME 列。registry 讀不到的邊界沿用 T12 的 `M9TestHooks.unhealthyTakeoverRegistry`（`TakeoverRegistryFaultMixin` 換的是 `TakeoverJudgment.root` 的 registry，開服提醒也經它判斷）。
  - Step 0：`m9_terminated_forgets_timeout_memory_only_after_release` 以反射呼叫 production 的 `CollapseService.terminated`；列還在 journal 時釋放照 production 的前置丟出，所以例外從 `terminated` 本身來。`M9PrepareWaitSupport.legacyLastWait` 以反射讀 `CollapseService.Track.prepare.lastWait`（只讀）。

## M9 T14：原生鏈 takeover（接管之後重啟，另立 phase 表）

M9 plan Task 14（spec V17、第 9 節「接管寫入已確認，修復與 checkpoint 之前，當機或停服」；使用者第 34 題「另立清單，既有 69 項與 W10 都不動（建議）」）。

- **為什麼另立一張 phase 表**：W10 的 crash phase 由固定的 m5 producer（`.worktrees/m6-w10-m5-producer`，m5 tag 的舊版 testmod）執行，它的 halt receipt 記的 `phaseTable` 是當時那份 69 項的表；consumer 的 `$tablePhases`、W10 的 `halt-phaseTable-identity` 與 run-all 的 7b（`$expectedCollapse`、每份 receipt 的 `phaseTable` 逐項比對）都要求逐項相同。新鏈若加進 `M5CollapseRecoveryProbe.PHASES` 與 `$chains`，完整回歸一定在 W10 與 summary 失敗。所以它在另一張表：testmod 的 `M9TakeoverRecoveryProbe`（自己的 phase 表只有 `takeover-crash`、`takeover-restart`，讀 `quantumchamber.m9takeover.*`，沒有這個屬性時不啟動），`m5-collapse-probe.ps1` 的 `$m9Chains`。`M5CollapseRecoveryProbe.PHASES`、`$chains`、`$tablePhases`、全部 W10 函式、run-all 的 `$expectedCollapse` 與 7b、`Assert-W10FullEvidence` 一個字都沒有改（「69 phase、31 HALT」照舊）。
- **共用程式只加參數或欄位**（預設值就是原行為）：`M5CollapseRun.Configuration.read(phases, Identity)`（屬性前綴、root 目錄名、evidence 位置、receipt 的 `producer`；`read(phases)` 以 `Identity.M5` 呼叫它，M5 的值與之前寫死的相同）；`Invoke-M5Phase` 的 `-PhaseTable`（核 receipt 的 `phaseTable` 用哪一張表，預設 `$tablePhases`）、`-Context`（預設 `$probeContext`）、`-Results`（預設 `$taskResults`）；`-Only` 的驗證接受兩張表的 chain 名；collapse summary JSON 加 `m9Phases`（`phases`、`phaseCount`、`w10` 不變）；run-all 的 `summary.json` 加 `m9Takeover`，SUMMARY 行最後加 `m9takeover=<phase 數>`。
- **執行**：`pwsh -NoProfile -File scripts/verification/m5-collapse-probe.ps1 -Only takeover`（不觸發 W10）；`-Only w10,takeover` 先照「W10 每輪固定 m5 producer → 現版 consumer」核 producer 身分與 UTF-8 console（65001），W10 照常跑完之後再跑 takeover。`-Only` 為空時（run-all）先跑 `$chains` 的全部，再跑 `$m9Chains`。takeover 的結果只進 summary 的 `m9Phases`，不進 `$taskResults`（`W10_AGGREGATE` 只看 `$chains`），另以 `M9_AGGREGATE` 核 takeover 的 phase 順序。root 是 `run/m9-takeover-<runId>-takeover`（Gradle 的 `runM9Takeover`，`-Pm9Takeover*`），evidence 在 `.superpowers/sdd/2026-12-10-m9-chamber-polish/takeover-<runId>-takeover/<phase>/`。只在本機（run-all），不在 GitHub CI。
- **內容**（`M5CollapseTakeoverChain`）：crash：原艙 X 以 NEW 塌縮到 U（(X,U) COMPLETE）→ 斷電結束通道 → 斷電協調到 OFF、`dismantleOrigin` 拆掉 X → 同一位置、同一朝向放回 Controller，協調器登記新艙 Y → Y 選 EXISTING U → PREPARE 接管（checked 寫入，(X,U) SUPERSEDED、(Y,U) COMPLETE）→ 修復之後、`DESTINATION_CHECKPOINT`（`ChunkSaveCheckpoint.save` 開始之前）halt，不存檔；chain 自己的條件是記憶體裡的 ledger 已是接管後的內容，所以 X 那一趟的 checkpoint 不會誤觸（不新增 crash 窗口、不改 `M5CollapseWindows`）。restart：開服時 ledger 是 schema 2、(X,U) SUPERSEDED（SupersededBy＝Y）、(Y,U) COMPLETE；索引建立的 INFO 記 SUPERSEDED 1 筆、這個位置唯一的紀錄是 Y、U 的 Controller／外殼／門受保護；Y 的列繼續 PREPARE 到 READY（外殼逐格等於 R-3 的表、門格 `panel` 等於公式、Controller 在）、跨越、終局；Y 的列從來不是 SEALED（每個 tick）。ERROR 的範圍：`quantumchamber` logger（不含以 class 命名的其他 logger），由 `onInitialize` 起到終局（`noError`），停服之後再核一次、涵蓋停服與最後一次存檔（`noErrorThroughStop`，`afterStop`）；停服存檔之後磁碟上的 ledger 仍是接管後的兩筆（`takenOverOnDiskAfterStop`）。重啟之後的準備走修復（`repairAtRestart`：「準備完成」記的是 REPAIR）、沒有再接管（`noTakeoverAtRestart`：接管的 INFO 0 則），只看路徑；不斷言修復格數與 checkpoint 次數（spec V17），修復格數記在 receipt 的 `repairWrittenAtRestart`、接管 INFO 數記在 `takeoverInfosAtRestart`。
- **run-all 的核對**（summary step 的 7c，在 7b 與 `Assert-W10FullEvidence` 之後）：`m9Phases` 恰為 `takeover:takeover-crash:halt:DESTINATION_CHECKPOINT`、`takeover:takeover-restart:stop:`；每份 receipt 的 `phaseTable` 逐項等於 M9 的表、`producer` 是 `M9TakeoverRecoveryProbe`；halt／stop 的結束條件同 7b；JVM (PID, StartTime) 與 startupNonce 與 M5 的 phases 合起來互不相同。第一次完整實跑在 Tier 3（T14 之後），失敗時回 T14 修。
- **takeover 失敗時的判讀（T14 修正輪 1，品質 M-4）**：takeover 排在 69 項與 W10 之後，任何 takeover 失敗都在 collapse summary 寫出之前拋出，run-all 的整個 `m5-collapse` step 失敗；那一次前面 69 項與 W10 的結果不採計。7b 要求 `only` 為空，不能只補跑 takeover，要整個 step（整份 run-all）重跑。takeover-restart 若只因真實 Windows atomic-move AccessDenied 的 ERROR 失敗（`noError`／`noErrorThroughStop` 收全部 `quantumchamber` 的 ERROR，原生存檔的 AccessDenied 也記在這個 logger），依 M9 沿用的 AccessDenied 單次重跑規則處理：保留原 root，換新 nonce 整份重跑。
- **T14 Step 0 的 log 改動**：被拒門權威時，SEALED 的列照舊每個 SID 一則 INFO；不是 SEALED 的列（不變量被違反）改記每個 SID 一則 WARN（`SiteOwnership.logDenied`）。擁有者的查詢丟出時，只有預期的「沒有這個 server 的索引」不記 log，其他例外（修正輪 1 起含不在 server thread 的 `IllegalStateException`）每種原因一則 WARN；回傳值照舊（讀不到）。

## M9 T15：人工 smoke 的開發開關（H01、H02、H07）

使用者 2026-12-12 選「加開發用開關，Tier 3 沿用（建議）」（原文見 M9 SDD `user-m9-t15-smoke-env-ruling-20261212.md`）：spec 11.2 的 H01（舊列逾時）、H02（一般門列逾時）、H07（回原艙的等待提示）要讓遊戲裡的準備或原艙核對一直卡住，又不縮短 5 分鐘的上限。做法是一個帶 testmod 的開發 dedicated server（Gradle run `smokeServer`），加兩個以啟動參數打開的開關。**只給人工 smoke 用**：不在 run-all、CI 或任何 gate 裡；release 與 sources JAR 不含它（testmod 不進 jar／sourcesJar，以 main-only 與 JAR 掃描核對）；它的證據一律是 `testmod-present`，不能當 main-only（H06 照舊用 release JAR）。

- **組成**（只改 testmod 與開發 run 設定，production 沒有改）：
  - `build.gradle` 的 run `smokeServer`（task `runSmokeServer`）：server run、`source sourceSets.testmod`、無頭（`nogui`）、runDir `run/smoke-server-<nonce>`。`-PsmokeNonce` 必填（沒有或是 `disabled` 時 `doFirst` 丟出）；nonce 只能是小寫英數與連字號。固定帶 `-Dquantumchamber.smoke.run=true`；`-PsmokeHoldPrepare`、`-PsmokeHoldHomeRoot`（只接受 `true`、`false`）轉成 `-Dquantumchamber.smoke.holdPrepare`、`-Dquantumchamber.smoke.holdHomeRoot`。testmod 的 `fabric.mod.json` 的 environment 是 `server`，所以用 server run，client 端用不帶 testmod 的開發 client 連進來。
  - testmod 的 `M9SmokeSwitches`（main entrypoint）：沒有 `quantumchamber.smoke.run=true` 時直接返回，不註冊任何 listener、不開任何閘門，其他 run（GameTest、原生 probe）的行為不變。smoke run 時：
    - testmod 的 M7 opt-in 閘門（`M7HomeTransferWindowMixin` 取消沒有登記的 `HomePassage.tick`、`M7EntryCoordinatorMixin` 擋沒有登記的投影艙出發）對整個 JVM 開放（`M7HomeProbe.enableHomePassageAll`、`enableEntryAll`，與原生 transfer／entry 族同一做法）。不開的話，帶 testmod 的伺服器上從投影艙出發、一般門旅程與回程都推不動。
    - `holdPrepare=true`：新的 testmod mixin `M9SmokePrepareHoldMixin` 在 `DestinationPreparer.preload`（舊列 `CollapseService.prepareUniverse` 與一般門列 `HomePassage.destination` 共用的目的地預載）的回傳點，把「全部 FULL」改回「還沒全部 FULL」。PREPARE 因此一直停在 LOADING（`WaitReason.PRELOAD_NOT_FULL`）：艙內參與者約每 10 秒（200 ticks）收到 `prepare_wait.loading`，同一段滿 6000 ticks（5 分鐘）逾時取消，上限不縮短。ticket 照常加上、chunk 照常載入，只是不回報 FULL。HOME 列不經這個預載，不受影響；不論目的地是 NEW 或 EXISTING、投影要不要修復都擋得住。
    - `holdHomeRoot=true`：每個 server tick 開頭看 journal，每一筆新出現的回程列（`HomeSessionRecord`）以 GameTest 的同一個接點 `M7HomeProbe.blockRootFull(sid, Integer.MAX_VALUE)`（`M7HomeRootFullDelayMixin`）擋住它的 A 準備票（HOME_PREPARE_PASSAGE，只有選 HOME 門的那一趟會取）。選 HOME 門之後 PREPARE 一直停在 ROOT：約每 10 秒 `home_wait.root`，不逾時；參與者關門照舊取消這一趟。V07 的 HOME ROOT 案擋 100 張，這裡不設上限。
    - 開關在 `SERVER_STARTED`（開服完成、第一個 tick 之前）安裝，log（logger `quantumchamber-testmod`）各一則 INFO：`smoke 開發伺服器（M9 T15，只給人工 smoke 用）：…holdPrepare=<值> holdHomeRoot=<值>`、`smoke 開關：擋住準備（…）`、`smoke 開關：擋住原艙核對（…）`；兩個都沒開時是 `smoke 開關：沒有打開（準備與原艙核對照常）`。生效時另記：`smoke 開關：擋住準備生效：session=…`（每個 SID 第一次一則）、`smoke 開關：擋住原艙核對：已登記回程列 session=… chamber=…`（每個 SID 一則）。
    - 防呆（開服之前就丟出）：smoke run 之外打開開關（`M9_SMOKE_SWITCH_OUTSIDE_SMOKE_RUN`）、值不是 `true`／`false`（`M9_SMOKE_SWITCH_VALUE`）、smoke run 混入 GameTest 或原生 probe 的屬性（`fabric-api.gametest*`，或 `quantumchamber.` 開頭而不是 `quantumchamber.smoke.` 的，`M9_SMOKE_RUN_FLAGS_MIXED`）、`quantumchamber.smoke.` 底下有不認得的屬性（`M9_SMOKE_SWITCH_UNKNOWN`）。
- **啟動**（PowerShell，在工作樹根目錄；先 `$env:GRADLE_OPTS='-Dorg.gradle.vfs.watch=false'`）：
  1. 選一個新的 nonce，建立 `run/smoke-server-<nonce>/`，放 `eula.txt`（`eula=true`；EULA 由使用者在 M0 同意，只寫在隔離的 run 目錄，同 `probe-common.ps1`）與 `server.properties`（至少 `online-mode=false`、`server-ip=127.0.0.1`、固定的 `server-port`，例如 25591）。不得用 `run/client-base` 或其他既有目錄。
  2. 擋住準備：`.\gradlew.bat runSmokeServer -PsmokeNonce=<nonce> -PsmokeHoldPrepare=true`；擋住原艙核對：`.\gradlew.bat runSmokeServer -PsmokeNonce=<nonce> -PsmokeHoldHomeRoot=true`；兩個都不給就是不開開關。伺服器無頭，指令從同一個終端的標準輸入下（例如 `op <名字>`、`stop`）。`op <名字>` 要等玩家上線之後再下：offline 模式的 UUID 依名稱大小寫而不同，玩家還沒上線就下，伺服器會以小寫名稱建出另一個 op（T15 smoke 的實際情形）。開關只在啟動時讀；要換開關，`stop` 之後以同一個 nonce、不同的 `-P` 再啟動（同一個世界）。
     - 使用順序：`holdPrepare` 會擋住所有舊列與一般門列的準備，包括從原艙 A 到投影艙 B 的那一趟；H02（從 B 經一般門出發）與 H07（從 B 選回家門）都要人先在 B。建議照這個順序：① 開 `holdPrepare=true`，在 A 做 H01；② 重啟、不開開關，走一趟 A→B；③ 以 `holdPrepare=true` 重啟，在 B 做 H02；④ 只開 `holdHomeRoot=true` 重啟，在 B 做 H07。兩個開關不要同時開（同時開就到不了 B）；其他 H 列不要開開關。直接以 `holdPrepare=true` 從全新世界做 H02，A→B 那一趟會在 5 分鐘後逾時（也就是 H01），多耗一次 5 分鐘（T15 開關審查 M-1）。
  3. 開發 client：`.\gradlew.bat runClient --args='--quickPlayMultiplayer 127.0.0.1:<port> --username <名字>'`（不帶 testmod；runDir 是 `run/client-base`，不開其中的世界）。要完全不碰既有目錄時，可改用 `.\gradlew.bat runClientProbe -Pm5ProbeNonce=<新 nonce> --args='…'`（runDir `run/client-probe-<nonce>`；它多載 `quantumchamber-clientprobe`、classpath 有 testmod 的 class 但 testmod 不以 mod 載入，兩者都沒有註冊 registry 項目）。
     - 用 `runClientProbe` 開全新的 client 目錄時，啟動之前先在 `run/client-probe-<nonce>/options.txt` 寫入 `onboardAccessibility:false` 與 `skipMultiplayerWarning:true` 兩行。沒寫的話，全新目錄第一次啟動會先停在無障礙引導畫面，`--quickPlayMultiplayer` 要等它關掉才執行，看起來像沒有連線（T15 開關實跑的第 2 次就是這樣；M5 F1b 記錄過同一現象）。`runClient`（`run/client-base`）不是全新目錄，推論不會遇到，沒有實跑。
- **限制**：
  - H01、H02 要選前往平行宇宙的一般門（NEW 或 EXISTING）。不準備目的地的門不會被擋，依 spec 也沒有逾時：H01 從原艙出發時是回到來源世界的門（SOURCE，不經 UNIVERSE 的 PREPARE）；H02 從投影艙出發時是「留在這裡」的門（`HomePassage.stays`）。
  - 開關不縮短上限，H01、H02 要真的等滿 5 分鐘；等待中 `CollapseService`／`HomePassage` 照常記 600 ticks 的「持續等待」WARN 與逾時的 WARN（production 的既有 log，不是錯誤）。
  - smoke run 的伺服器對整個 JVM 開放了 M7 opt-in 閘門；這只在 smoke run 發生，不影響 GameTest 與原生鏈（它們沒有 `quantumchamber.smoke.run`）。
  - 只用 `.\gradlew.bat runSmokeServer` 啟動。`smokeServer` 沒有設 `ideConfigGenerated false`，從 IDE 產生的執行設定直接啟動時不經 Gradle 的 `doFirst`，會略過 nonce 檢查、落在共用的 `run/smoke-server-disabled`（T15 開關審查 M-4，列在 M9 note 技術債表）。
  - Gradle 主控台（`runSmokeServer` 的標準輸出）裡的中文是亂碼：遊戲 JVM 經 Gradle 轉出的主控台用系統編碼，不是 UTF-8。看開關的 INFO 與其他 log 原文，讀 `run/smoke-server-<nonce>/logs/latest.log`（UTF-8）；不要以主控台的字判斷開關有沒有生效。
  - 開服時 log 另有兩種 WARN，都不是 QuantumChamber 的錯誤：offline 模式的 WARN 4 則（`online-mode=false`），以及 Fabric 的 dev warning `Untranslated Item Tags` 1 則（來源是 testmod 的 item tag `quantumchamber:seal_marker` 沒有翻譯，以 `-Dfabric-tag-conventions-v2.missingTagTranslationWarning=VERBOSE` 核對過）。

