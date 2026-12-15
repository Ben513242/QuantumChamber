# M10 高階艙體：實作計畫

> **For Claude:** 依本計畫逐片實作；每片派一位實作者（子代理），完成後依「審查」欄派審查席。controller 只做分派、核對與 commit。

- **目標**：照 binding spec v1.0（[`2026-12-15-m10-advanced-chamber-design.md`](../specs/2026-12-15-m10-advanced-chamber-design.md)）做出與 7×7×7 並存的 11×11×11 高階艙體。
- **基線**：Minecraft 1.21、Yarn 1.21+build.9、Fabric Loader 0.17.2、Fabric API 0.102.0+1.21、Loom 1.7.4、Java 21、Gradle 8.8、PowerShell 7。
- **與 spec 的關係**：本計畫和 spec 衝突時以 spec 為準。本計畫的決定（第 2 節）只補 spec 沒定的實作細節，不改玩法、不縮小驗收。明列的偏離只有一項：
  - spec 3.1 寫外裝甲判定的輸入是 `ChamberBlockView`。但 `ChamberBlockView` 分不出基岩與合金，做不到 3.1 要求的「有沒有基岩」，所以改讀 `BlockState`（P1 節，審查 I-1）。
  - 分類規則仍是 `WorldChamberBlockView.cellOf`，判定結果和 spec 相同。這是技術細節，不涉及玩法或存檔，不另問使用者（controller 的決定）。
- **狀態**：定稿。初稿經一席審查（C0／I7／M8），controller 讀碼核實後全數處理，處置見各節標的審查項。之後開始 P1。
  - 2026-12-15 18:2x：依 spec v1.1（使用者追加的天然基岩層裁示），新增 P3a 一節，並修改 P-3 的高階錨點。

## 0. 讀法

- 行號以本工作樹為準，省略 `src/main/java/dev/quantumchamber/` 前綴。每片的 Step 0 先讀碼核對本計畫與 spec 引用的行號；不符時照實回報 controller，不自行改設計。
- 「V-n」是 spec 第 10.1 節的驗收列，「P-n」是本計畫第 2 節的決定。

## 1. 共通限制與門檻

- **工作樹與 git**：
  - 只在 `.worktrees/m10-advanced-chamber` 工作，一律用絕對路徑。
  - 實作者不 commit；controller 在審查通過後逐檔 stage、commit、push。
  - 子代理跑 GameTest 或 M7 段期間，controller 不在同一工作樹 commit。
- **跑 Gradle 前**：
  - `$env:GRADLE_OPTS='-Dorg.gradle.vfs.watch=false'`
  - `chcp.com 65001 > $null; [Console]::OutputEncoding=[Text.UTF8Encoding]::new($false)`
- **紅線**（先停下來回報 controller，由 controller 問使用者）：
  - 改保護檔 `HomeClosure`、`HomeRootFence`、`HomeRootTickets`；
  - 改 M7 T4 testmod 檔：`M7HomeClosureGameTests`、`M7HomeClosurePhases`、`M7HomeChainPhases`、`M7HomeCloseWindowMixin`、`M7HomeFenceStartupProbe`、`M7HomeReceiptWindowMixin`、`M7NativeSaveFault`、`scripts/verification/m7-home-probe.ps1`；
  - spec 以外的存檔欄位；
  - 放寬測試時限；
  - 新增 CI 段；
  - 改玩法規則。
- **spec 第 11 節的保護檔前提**，每片都要守住：
  - `validate` 的語意與簽名；
  - `homeChunks`；
  - `ChamberOriginAuthority` 與 `Home` record；
  - `ChamberFrame` 的兩參數建構；
  - `RootEvent`；
  - `ChamberRecord` 的 9、8 參數建構子；
  - `registerOrigin` 的 3 參數版本；
  - `inspectEntry` 的簽名與 enum；
  - 反射名稱 `records`、`projectionIndex`、`homeChunks(ChamberFrame)`；
  - 1 參數的 `volumeChunks`。
- **測試**：
  - 測行為，不新增綁死實作細節的原始碼守門。
  - 每個新測試要說得出防哪個真實風險（spec V-row 的「防的風險」欄）。
  - 不假造結果；失敗照實回報，保留證據 root。
- **程式碼健康**：新邏輯放新的小類別，不往 `HomePassage`、`CorridorPageManager`、`SuperpositionSessionManager` 這類破千行的檔裡堆。
- **檔案安全**（審查 M-4）：
  - 測試期間不讀、不掃 `run/`；受保護世界不開。
  - push 與手動觸發 CI 都避開本機 06:45～08:00。
  - 長時間測試開始前，先核對 Windows Update 有沒有待重開機。
- **常用指令**（在工作樹根目錄，pwsh）：
  - 全套 JUnit：`.\gradlew.bat test`
  - default GameTest：`pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode GameTest -Label <名稱>`
  - M5 GameTest：同上，改成 `-Mode M5GameTest`
  - M7 段：`pwsh -NoProfile -File scripts/verification/m7-ci-gametest.ps1 -Platform Windows -Segment <段名> -ExpectedHead (git rev-parse HEAD) -OutputRoot <root>`。段名見 `scripts/verification/m7-inventory.json` 的 `gametestSegments`。
  - 單條 M5 跨重啟鏈：`pwsh -NoProfile -File scripts/verification/m5-collapse-probe.ps1 -Only <鏈名>`
- **時限**（審查 I-6）：
  - M7 每段總時限 600 秒（`m7-ci-gametest.ps1:4`），慣例超過約 450 秒先回報；
  - M5 GameTest 那一步上限 35 分，回報線約 1600 秒（`build.yml:733-739`）；
  - M5 跨重啟那一步上限 60 分（`build.yml:486`）。
  
  估計會超過時，開工前先回報 controller。放寬時限與新增段都是紅線。

## 2. 本計畫的決定

- **P-1　等級的型別**：chamber 套件新增 `ChamberTier` enum：`STANDARD(7)`、`ADVANCED(11)`，提供 `size()`。
  - NBT 一律存 int 11，只有 ADVANCED 才寫（spec 7.1、7.2）。
  - collapse 可以引用 chamber，反過來不行（`ChamberCollapseDependencyGuardTest`）。
- **P-2　新類別的名稱**：
  - `chamber/ChamberTierGeometry`：spec 第 2 節的幾何；
  - `chamber/ArmorJudgment`：spec 3.1 的判定；
  - `chamber/ArmorConversion`：spec 4.1 的轉換。
  
  實作時可以改名，但每個類別只放一件事。
- **P-3　GameTest 的高階艙 fixture**：
  - 不新增模板。高階錨點一律定義為「7×7×7 的錨點＋(0,2,0)」，例如 NORTH 是 (7,9,4)。
  - 四個朝向的外框範圍都落在 x、z 2..12、y 1..11，塞得進 `m1_empty`（16×12×16）。
  - P1～P3 用的是「＋(0,1,0)」，外框範圍 y 0..10。P3a 改成「＋(0,2,0)」：GameTest 模板的原點在世界 y=−60，原本外裝甲的底面正好落在主世界底下 5 層，會碰到天然基岩層的規則（spec 第 17 節）。
  - `ChamberGameTestBuilder` 的高階 overload：
    - 帶外裝甲的 `BlockState` 參數（V07 要用基岩）；
    - 夾層預設是空氣，測試要放紅石時另外寫；
    - foundation 版與 session 版，依 P2、P3 實際需要加。
  - 高階 fixture 各自帶自己的 POWER（Controller 上方 local (3,7,0)）、拉桿與 controller 存取，**不得混用 7 的常數**（審查 I-4）。會撞到的既有常數：
    - `ChamberGameTestBuilder.CONTROLLER`／`controller(context)`（`:13`、`:80-82`），在高階艙是門格；
    - `M5GameTestSupport.java:584` 的 `POWER = CONTROLLER.up()`，正好是高階艙的 Controller；
    - `M2CorridorGameTests.NativeEntry`（`:2541-2543`）寫死 y=7 的錨點與拉桿。
  - 兩座艙的佈局（V04 的鄰艙、V05、V12）：兩座 11 的跨度剛好 16。在該片的 Step 0 決定是偏移放進模板，還是比照既有 (24,0,0) 的做法放到模板外並寫明清理方式（審查 M-3）。
  - 7×7×7 的 overload 與常數一字不改。
- **P-4　第一段的即時等級**：
  - 放在記憶體裡的小類別，以 chamber uuid 為 key，由 `ChamberPowerCoordinator.refreshNow` 在外殼轉換之前更新；輝光與外裝甲轉換讀它。
  - 不寫任何檔案，關服就清空。
  - P3 把輝光與轉換改讀登記 Tier，並移除這個小類別。
- **P-4a　第一段不看重疊**（審查 M-7，controller 決定接受）：
  - 即時等級不做重疊檢查，所以鄰艙的外殼若剛好排在本艙的外裝甲位置上，可能被當成外裝甲，那格的基岩會被轉成合金。
  - 轉換只把基岩寫成合金預設狀態、從不改合金，不會和鄰艙的外殼轉換互相改寫；結果和鄰艙自己的內壁轉換相同（M9 6.1.5）。
  - 第二段的登記等級有重疊檢查（spec 3.3），不會發生。
- **P-6　輝光取樣**（spec D-6，審查 M-1）：層數取 `ceil(高度 / 1.9)`，取樣上限 48（現值 `SAMPLE_BUDGET=24`，`ChamberGlowPattern.java:10`）；tier 7 輸出不變。
- **P-7　把 3 當成「不支援版本」的既有測試**（spec 第 12 節，審查 M-2）：`ChamberRegistryStateTest:125-133` 與 `M9ProjectionLedgerSchemaTest:130` 的探測值改成 4，意圖不變。
- **P-8　跨重啟鏈的表**（審查 M-8）：照 spec 8.7「比照 M9 另立的表」，另立 M10 的 probe 與 phase 表，不併進 M9 的表。
- **P-5　V-row 的落點**：照 spec 10.1 的層別。
  - default run：新類別 `M10ChamberGameTests`，batch 前綴不要以 `m4_normal_`、`m4_legacy_runtime`、`m5_universe`、`m6_universe`、`m7_home` 開頭。
  - M5 run：新類別 `M10UniverseGameTests`，列進 `gates.ps1` 的 `$M5RunClasses`、各自一個 batch、輸出 catalog delta。
  - M7 段：新案例加進既有的 `ExploreTrip`、`EntryTrip` 段的類別，列進 `m7-inventory.json`。
  - 新類別都要登記在 testmod 的 `fabric.mod.json`。

## 3. 檔案責任

| 檔案 | 片 | 改動 |
|---|---|---|
| `chamber/ChamberTier`（新） | P1 | enum 與尺寸 |
| `chamber/ChamberTierGeometry`（新） | P1 | 外框範圍、外裝甲、夾層、門前通道、`owns`、`invariant`、`bounds(frame, tier)` |
| `chamber/ArmorJudgment`（新） | P1 | 讀外裝甲 553 格；同時回報「有沒有基岩」 |
| `chamber/ArmorConversion`（新） | P2 | 外裝甲基岩轉合金預設狀態 |
| 即時等級小類別（新，P3 移除） | P2 | P-4 |
| `chamber/ChamberPowerCoordinator` | P2、P3 | 判定、轉換、輝光的呼叫點；P3 的等級時機與 `setTier` |
| `chamber/ChamberGlowEmitter`、`ChamberGlowPattern` | P2 | bounds 依等級、層數涵蓋到頂 |
| `chamber/ChamberRecord`、`ChamberRegistry`、`ChamberRegistryState` | P3 | `tier` 欄位、`setTier`、重疊、`findAt` 擁有格、schema 3 |
| `chamber/SurvivalMining`、`ChamberMaintenanceInteraction` | P3 | 經 `findAt` 自然生效；核對呼叫點 |
| `collapse/ProjectionLedger`、`CollapseAuthorities`、`ProjectionTakeover` | P4 | `Entry.tier`、schema 3、寫入契約、接管 |
| `collapse/HomeEndpointAuthority` | P4 | 比對不看尺寸 |
| `collapse/ProjectionProtectionIndex` | P4 或 P5 | `confirmed` 比尺寸（P4）；`Indexed` 外框範圍與不變量（P5） |
| `collapse/ProjectionWriter`、`DestinationPreparer`、`ProjectionArrival`、`CollapseService` | P5 | 寫入、尺寸來源、到達、衝突、volumeChunks |
| testmod：`ChamberGameTestBuilder` | P2 | 高階 overload（P-3） |
| testmod：`M5GameTestSupport`、`M5UniverseSupport`、`M2CorridorGameTests.NativeEntry`、`M7ExploreFixture` | P5 | 高階原艙的 fixture（P-3，不混用 7 的常數） |
| testmod：`ProjectionWriterCrashWindowMixin`、`ProjectionWriteFaultMixin` | P5 | 改掛 4 參數 `write` |
| testmod：新 probe、`build.gradle`、`m5-collapse-probe.ps1`、`cross-restart-check.ps1`、`build.yml` | P6 | 跨重啟鏈（spec 8.7） |
| `README` | P6 | 降版表、已知限制、高階艙說明 |

## 4. 各片

### P1：幾何與外裝甲判定（第一段）

- **目標**：spec 第 2 節與 3.1。只新增類別與 JUnit，不改任何既有 main 檔。
- **Step 0**：
  - 讀 `ChamberGeometry`、`ChamberSpaceCoordinates`、`ChamberDetector`、`ChamberBlockView`、`WorldChamberBlockView.cellOf`、`ChamberCell`；
  - 讀測試範本：`src/test` 的 `ChamberDetectorTest`、`M9StructureJudgmentTest`；
  - 核對 spec 第 2、3.1 節的行號。
- **改動**：
  - 新增 `ChamberTier`、`ChamberTierGeometry`、`ArmorJudgment`。
  - `ArmorJudgment` 回傳「成立與否」與「外裝甲裡有沒有基岩」（審查 I-1）。
    - `ChamberBlockView.cellAt` 只回傳 `ChamberCell`，基岩和合金都歸成 `BEDROCK`（`WorldChamberBlockView.java:25-26`、`ChamberCell.java:4`），分不出基岩。
    - 所以輸入改成讀 `BlockState` 的函式，例如 `Function<BlockPos, BlockState>`：以 `WorldChamberBlockView` 的分類規則判斷成立，同時記下 `isOf(Blocks.BEDROCK)`。
    - 不改 `ChamberBlockView` 介面。
    - JUnit 比照 `M9StructureJudgmentTest:32-42` 的 Bootstrap 寫法，建立真的 `BlockState`。
  - `bounds(frame, STANDARD)` 必須和 `ChamberGeometry.bounds(frame)` 相同。
  - 新的座標換算不經 `requireLocalCoordinate`；`ChamberGeometry` 不改。
- **測試**（JUnit）：
  - V01：四個朝向的格數，以及 tier 7 逐格與現行相同；
  - V02：成立、缺任一格不成立（含角與正面裝甲框）、夾層與門前通道放任何方塊都不影響、四個朝向。
  - 預期值以手寫的 local 座標規則產生，不從被測的類別推導（比照 `ChamberDetectorTest.java:98` 的作法）。
- **驗證**：Tier 1，本機 `.\gradlew.bat test`。P1 不影響 GameTest。
- **審查**：一般片，一席。
- **commit**：`feat(m10): P1 高階艙幾何與外裝甲判定`。

### P2：即時等級、外裝甲轉換、輝光（第一段結束）

- **目標**：spec 3.2、第 4 節。
- **Step 0**：
  - 讀 `ChamberPowerCoordinator.refreshNow`（約 `:60-200`）、`convertsOriginShell`、`ChamberGlowEmitter`、`ChamberGlowPattern`、`ShellTargets.convert`、`M9AppearanceWriteGuardTest`；
  - 確認轉換的新類別不會撞到守門測試的規則。
- **改動**：
  - P-4 的即時等級；
  - `ArmorConversion`（spec 4.1 的條件，第一段用即時等級）；
  - 輝光改用 `bounds(frame, tier)`，取樣照 P-6；
  - `ChamberPowerCoordinator` 加接受 `BlockBox` 的 `boundsLoaded`（spec 3.1，審查 M-8）；
  - testmod builder 的高階 overload（P-3）。
- **測試**：
  - V07：
    - JUnit：輝光樣本的位置；
    - default GameTest（`M10ChamberGameTests`）：外裝甲基岩轉成合金、鄰格的觀察者沒有觸發、已是合金的格不改、tier 7 艙的轉換與輝光照舊。
  - `M9AppearanceWriteGuardTest` 照舊通過。
- **驗證**：Tier 1，`.\gradlew.bat test` 加上 `pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode GameTest -Label m10-p2`。
- **審查**：一般片，一席。
- **第一段結束**：controller 向使用者回報可以停在這裡。是否繼續第二段，依使用者 [E1]「分兩段做」。controller 讀法：使用者已選「開始 P1」，沒有說要停，所以照常進 P3，只在回報裡註明這裡是可停點。

### P3：登記檔 schema 3、等級時機、原艙保護（高風險）

- **目標**：spec 3.3、3.4、第 5 節、7.1。
- **Step 0**：
  - 讀 `ChamberRecord`、`ChamberRegistry`（重疊、`findAt`、`putLoaded`、`removeOrigin`、`setEnabled`、`setPowerState`）、`ChamberRegistryState`（`:94`、`:115`、`:168-217`）、`ChamberPowerCoordinator`（`:120-163`、`:352-386`）、`ChamberProtectionService`、`SurvivalMining`、`ChamberMaintenanceInteraction`、`ProjectionProtectionIndex:337-342`；
  - grep `findAt(`、`new ChamberRecord(`、`registerOrigin(`。
- **改動**：
  - `ChamberRecord.tier`，保留 9、8 參數建構子；`setEnabled`、`setPowerState` 帶 tier；
  - `registerOrigin` 加帶 tier 的版本；`setTier`（先移除、再加入）；
  - 重疊用外框範圍；`findAt` 改擁有格；
  - 等級判定抽成純函式的小類別（比照 `convertsOriginShell`，`ChamberPowerCoordinator.java:244`）。輸入包含注入的「外框範圍已載入」判斷，V04 才能用 JUnit 測「沒載入」（審查 I-2）。
  - 等級時機：記錄不是 POWERED 而且有電；外框範圍沒載入時不判定。
  - 第一次登記併進 `registerOrigin`：
    - 先以 11 檢查重疊，撞到就改用 7 登記；7 也撞到才照現行回 OVERLAP、`settle(INVALID)`（`ChamberPowerCoordinator.java:134-138`）。
    - 照字面實作會讓高階艙因 11 重疊而不能用，違反 spec D-4（審查 I-2）。
  - 輝光改讀登記 Tier。外裝甲轉換只在「本次刷新的 3.3 判定得到 11」時做，不看登記 Tier，所以 OFF 期間過期的 11 不會觸發（spec 4.1，審查 I-3）。移除即時等級。
  - schema 3 由內容決定。
- **測試**：
  - V03（JUnit codec）；
  - V04（JUnit 等級時機，以注入的載入判斷測「沒載入」；GameTest 測升級、降級與保護跟著更新）；
  - V05（JUnit 重疊）；
  - V06（GameTest：`mayMutate`、破壞不掉落、夾層紅石照常、夾層拉桿斷電後回 OFF）。
  - `ChamberRegistryStateTest:68`、`:120` 照 spec 第 12 節確認仍成立；`:125-133` 照 P-7 改成 4。
- **驗證**（審查 I-5）：Tier 1，`gradlew test`、default GameTest、M5 GameTest、本機 M7 `Main` 段。`Main` 段含 T4 的 `M7HomeClosureGameTests`，它用 9 參數建構子並以反射取用 `records`。其餘 M7 段交給合併前的重型 CI。
- **審查**：高風險，兩席（規格、技術）平行審；只對壞檔、保護失效、斷不了電做少量定向負控。

### P3a：天然基岩層（spec v1.1 第 17 節）

- **來源**：使用者追加裁示「照建議修，連 M9 內壁一起」（2026-12-15 17:3x）。
- **改動**：
  - 新增純判定小類別：`bottomY`～`bottomY+4`，以及地獄的 123～127；
  - `ShellTargets.convert` 與 `ArmorConversion.convert` 跳過這些格。`M9AppearanceWriteGuardTest` 照舊通過，不改；
  - testmod 的高階錨點改成「＋(0,2,0)」（P-3）。
- **測試**：
  - JUnit：判定的邊界；
  - default GameTest：7×7×7 的地板、高階外裝甲的底面落在底下 5 層，那些格維持基岩、其他格照常轉換，並先斷言前提。
  - 檢查既有 fixture 與跨重啟 probe：有沒有外殼格落在底下 5 層、又斷言轉成合金。
- **驗證**：Tier 1，跑 `gradlew test`、default GameTest、M5 GameTest。投影的外觀維護也走 `ShellTargets.convert`，所以 M5 GameTest 要跑。
- **審查**：一席。

### P4：ledger schema 3、寫入契約、接管、HOME 端點（高風險）

- **目標**：spec 6.7、6.8、7.2；`ProjectionProtectionIndex.confirmed` 比尺寸。
- **Step 0**：
  - 讀 `ProjectionLedger`（`:33-43`、`:60-102`、`:154-265`）、`CollapseAuthorities.writeProjection`（`:595-626`）與 `writeTakeover`（`:645-673`）、`ProjectionTakeover`、`HomeEndpointAuthority:80-135`、`ProjectionProtectionIndex.confirmed`（`:236-252`）；
  - grep `new ProjectionLedger.Entry(`。
- **改動**：
  - `Entry.tier`（保留 6、7 參數建構子）；
  - schema 3；
  - `with` 的尺寸不變量；
  - `writeProjection` 的 CORRUPT 與回傳實際寫入的那筆；
  - `writeTakeover` 的前置判斷。`ProjectionTakeover.java:47` 傳進去的 `self` 以 6 參數建構，tier 固定 7；`CollapseAuthorities.java:631` 註明 `self` 只取 key 與位置。所以 CORRUPT 只比 ledger 裡本艙既有的 PENDING 和被接管各筆的尺寸，不比請求帶的尺寸（審查 M-6）；
  - `takeover` 沿用尺寸；
  - `HomeEndpointAuthority` 的比對；
  - `confirmed` 比尺寸。
  
  P4 時 production 還不會寫出 tier 11 的 entry（P5 才接），所以這片的行為改變只能用 JUnit 觀察。
- **測試**：V08（JUnit）；`M9ProjectionLedgerSchemaTest:130` 照 P-7 改成 4。
- **驗證**（審查 I-5）：Tier 1，`gradlew test`、M5 GameTest、本機 M7 `Select` 段，可加 `Entry` 段。`HomeEndpointAuthority` 的精確比對由 `Select` 段的 `M7HomeAuthorityGameTests.only_exact_complete_projection_resolves` 直接測；`EntryTrip`、`ExploreTrip` 留給 P5。
- **審查**：高風險，兩席。

### P5：投影寫入、尺寸來源、到達、衝突、保護索引（高風險）

- **目標**：spec 6.1～6.6、6.9。
- **Step 0**：
  - 讀 `DestinationPreparer`（`:190-310`、`:431-452`）、`ProjectionWriter`（全檔）、`ProjectionArrival`（全檔）、`ProjectionProtectionIndex`（`:315-354`、`:423-453`）、`CollapseService`（`:620-630`、`:735-745`）、`TakeoverJudgment:118-128`；
  - 兩個 writer mixin；
  - 高階原艙的 fixture（審查 I-4），照 P-3 各自帶 POWER、拉桿與 controller 存取：
    - M5：`M5UniverseSupport.openOrigin`、`M5GameTestSupport.DormantOrigin` 與 `POWER`（`:584`）、預載 helper（`:1039-1050`）；
    - M7：`M7ExploreFixture`、`M2CorridorGameTests.NativeEntry`（`:2536-2543`）。
  - 驗證 README（`scripts/verification/README.md`）「新增 M5 GameTest」的第 1～8 點（審查 M-4）。
  - **時限估算**（審查 I-6）：
    - 讀最近一次重型 CI 的 `ExploreTrip`、`EntryTrip` 段與 M5 GameTest 那一步的實測時間，逐段估加了多少案例、多花多少時間；
    - README:1169 記載 `ExploreTrip` 已經接近 450 秒；
    - 超過回報線時，開工前回報 controller，由 controller 問使用者（比照 M9 第 32 題）。
- **改動**：
  - 4 參數 `write` 與 targets（FIRST_WRITE 1331 格、REPAIR 771 格）、`loaded` 與擋人範圍；
  - `DestinationPreparer` 的尺寸來源，照 spec 6.1 的順序，含第 3 點「11 外框範圍超出目的世界高度時用 7」（審查 M-8）；衝突；volumeChunks；
  - `ProjectionArrival` 帶尺寸；
  - `ProjectionProtectionIndex.Indexed` 的外框範圍與不變量判斷，退化模式維持本體；
  - 兩個 mixin 改掛 4 參數 `write`。
- **測試**：
  - V09、V10、V11 的 M5 部分、V12、V13：`M10UniverseGameTests`（M5 run）；
  - V11 的 M7 部分：`ExploreTrip` 段；
  - V14：`EntryTrip` 段。
- **驗證**：Tier 1，`gradlew test`、M5 GameTest、本機 M7 `ExploreTrip`、`EntryTrip` 段、default GameTest。另外跑 `m5-collapse-probe.ps1 -Only w4,w6x`：P5 改了 crash window mixin 的掛點，要確認用這些窗口的鏈仍然打得到窗口（審查 M-5）。
- **審查**：高風險，兩席；只對吞物、誤殺、白拿做少量定向負控。

### P6：跨重啟鏈、W10、README、人工 smoke 說明

- **目標**：spec 第 8 節第 7 點（V15）、W10、README。
- **Step 0**：
  - 讀 `M9TakeoverRecoveryProbe`、`build.gradle:124-138`、`m5-collapse-probe.ps1`（`:102-106`、`:502-505`、`:719-740`）、`cross-restart-check.ps1`（`:7`、`:31`）、`build.yml`（`:486-516`）；
  - 照 P-8 另立 M10 的表；
  - probe 不經 TestContext，要另寫一個建高階原艙的 fixture，比照 `M5CollapseFixture.placeChamber`（`:189-203`）只蓋 7×7×7 的寫法（審查 M-8）。
- **改動**：
  - 新鏈 1 條 2 phase：高階 FIRST_WRITE 寫到一半當機，重啟後照 entry 尺寸重做；
  - README 的高階艙說明、降版表、已知限制（spec 7.4、第 14 節）；
  - 人工 smoke 的白話說明（spec 10.2，代操作另外取得授權）。
- **驗證**：
  - 本機只跑新鏈（`m5-collapse-probe.ps1 -Only <新鏈>`）與 W10（`-Only w10`）。完整的跨重啟鏈與 `cross-restart-check.ps1` 交給重型 CI 的 `cross-restart-native`，本機不重複跑（Tier 3 已退場，審查 I-7）；
  - 之後在分支上手動 dispatch 重型 CI（`gh workflow run build.yml --ref codex/m10-advanced-chamber -f run_heavy_probes=true`），Windows 各 job 都要綠。
- **審查**：一般片，一席。
- 合併 main、打 tag、退役工作樹都要另問使用者。

## 5. 完成定義

- spec V01～V16 都有對應的測試而且通過，或在 CI 綠燈裡；W10 通過；重型 CI 的 Windows 各 job 都綠。
- 三個保護檔與 M7 T4 testmod 檔沒有改動（`git diff --stat main..HEAD` 核對）。
- release JAR 不含 testmod、gametest、fault mixin 或 probe 類別（CI 既有檢查）。
- note 的交回紀錄每片 10 行以內：改動摘要、跑了哪個 Tier、已知遺留。
