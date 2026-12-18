# G1：艙體狀態查詢＋新手指引：實作計畫

- 依據：spec v1.0 `docs/superpowers/specs/2026-12-18-g1-chamber-status-design.md`（下稱 spec）。範圍、字句、裁示與決定都以 spec 為準，本計畫只寫做法與驗證。
  - 例外一：讀碼勘誤第 1、2 點是使用者 2026-12-18 的裁示，原文在 note「寫 plan 前的事實收集與兩題裁示」節。
  - 例外二：讀碼勘誤第 14 點補了兩句字句，是 spec 原句拿掉大小。F1 寫進 spec 修訂並請使用者確認。
- 狀態：v0.4（2026-12-18）。
  - v0.3：11:1x 使用者確認開始實作，並同意讀碼勘誤第 2b、14 點，原文在 note「plan 審查與確認」節。
  - v0.1 經一席審查（C1／I4／M20），v0.2 全數處理。
  - v0.2 經同一席窄範圍複審（C0／I1／M4），v0.3 全數處理。
  - 處理對照見文末「審查處理」。
  - v0.4：依使用者「複雜問題另派 Fable 子代理審查」的指示，獨立審查 1 之後加讀碼勘誤第 20～28 點，並更正第 6、9 點。都是 controller 的決定，不改玩家看得到的規則。
- 工作樹 `C:/Users/Ben/Documents/minecraft QuantumChamber/.worktrees/g1-chamber-status`，分支 `codex/g1-chamber-status`。git 指令加 `-c safe.directory="C:/Users/Ben/Documents/minecraft QuantumChamber"`，在工作樹目錄執行。
- 寫 plan 用的事實在 `.superpowers/sdd/2026-12-18-g1-chamber-status/plan-facts.md`（不進 git），本計畫寫「事實 §n」。審查報告在同一個資料夾的 `plan-review-1.md`。
- 路徑記號：

  | 記號 | 路徑 |
  |---|---|
  | `P/` | `src/main/java/dev/quantumchamber/` |
  | `R/` | `src/main/resources/` |
  | `J/` | `src/test/java/dev/quantumchamber/` |
  | `T/` | `src/testmod/java/dev/quantumchamber/`（gametest 以外的 testmod 類別） |
  | `G/` | `src/testmod/java/dev/quantumchamber/gametest/` |
  | `S/` | `scripts/verification/` |
- 共通規則（AGENTS）：
  - 逐檔 stage；push 與手動 dispatch CI 之前先 `Get-Date`，避開 06:45～08:00；
  - 子代理不 commit，controller 審查之後逐檔 commit；
  - 正式類別名稱不可含 Probe；
  - 不改保護檔（`HomeClosure`、`HomeRootFence`、`HomeRootTickets`）與 M7 T4 的 testmod 檔（清單見事實 §3.1）；
  - 不放寬時限、不加 CI 段、不改 `build.yml`；不新增存檔 schema；
  - 測試期間不讀 `run/`；不假造結果；
  - 每片結案紀錄 10 行以內，寫在本任務 note。
- 每個新的 GameTest 類別都要在 testmod 的 `src/testmod/resources/fabric.mod.json` 的 `entrypoints."fabric-gametest"` 註冊（前例 `:69-70`）。本機 `gates.ps1` 的 Assert-Scope 抓得到漏註冊；CI 的下限檢查抓不到。

## 全域約束（照抄 spec）

- 查看不改世界（spec 1.1 第 2 點、D-2）。下列都不做：
  - 開關門、切換啟用；
  - 載入區塊、取票；
  - 寫方塊、block entity 或存檔；
  - 登記艙、改等級；
  - 設或清記號；
  - 吃掉或送出其他提示。
- 只用 spec 2.2 節的純讀來源與第 7 節新增的純讀方法；spec 2.3 節的呼叫一律不准。
- 讀結構之前，先確認 7×7×7 本體的區塊都已載入；這座艙自己的電用快取（spec D-3）。
- 投影艙的原艙沒載入時，用登記紀錄的最後記錄，不載入（spec D-4）。
- 兩個入口共用讀取與組報告，結果相同（spec D-1）。報告用 `player.sendMessage(..., false)`，只給查看的人（spec D-7）。
- 指令只限玩家本人，用玩家本身的眼睛位置與視線做 raycast（spec 3.1）。
- 望遠鏡入口：
  - 不蹲下、主手拿望遠鏡；
  - 回傳「已處理」，門不動；
  - client 端不呼叫 server 的東西（spec 3.2）。
- 右鍵節流 20 ticks，以玩家 UUID 為 key；`SERVER_STOPPED` 與玩家離線時清除；指令不節流（spec 3.3、D-6）。
- 讀取與組報告整段接住例外，讀不到就回一行；WARN 同一原因只記一次。個別欄位讀不到時，只那一欄寫「無法確認」（spec 3.4、D-14）。
- 「出發」行用 spec 4.3 的甲乙丙丁判斷；字句照 spec 附錄 A，另加讀碼勘誤第 2、14 點。
- 不顯示座標、UUID、session、其他玩家的名字；人數只用計數（spec D-8）。
- chamber 套件經 port 呼叫 status 套件，不 import collapse 與 status 的實作（spec D-9）。
- 新手指引全是資料檔；手冊書名用可翻譯的 `custom_name`（spec D-10、D-13）。
- 新 key 前綴：`message.quantumchamber.status.`、`advancements.quantumchamber.guide.`、`book.quantumchamber.manual.`；zh_tw 與 en_us 同步（spec D-11）。

## 讀碼勘誤（2026-12-18 寫 plan 與審查時核對；第 1、2 點是使用者裁示）

1. **V06、V07 放 M5 run**（使用者裁示第 1 題，選「放 M5 run（建議）」）：
   - spec 9.1 寫「放在 default GameTest run」。但 default run 的 boundary oracle 要求整輪前後 catalog 與世界清單不變（比對在 `G/M4GameTestBoundaryProbe.java:44-48`），投影艙又一定要配置宇宙。
   - batchId 用 `m5_universe_g1_` 開頭（`G/mixin/M4LegacyGameTestFilterMixin.java:44`）。M5 run 每次 push 都跑，不算新增 CI 段。
   - **M5 run 的規則**（R1b 一定要守）：
     - 新類別要加進 `S/gates.ps1:418` 的 `$M5RunClasses`，不然本機 gates 會 throw（`:428-429`）。也要加進 `S/README.md`「新增 M5 GameTest」的類別清單。前例是 M10（`:416-417`）。這只是本機驗證腳本的類別清單，不是新增 CI 段，也不改 `build.yml`。
     - 每個 test 的第一個動作是 `M5UniverseHold.begin(context, "<方法名稱>")`；最後一個動作是 `complete(context, expectedDelta)` 或 `awaitConvergedThenComplete(...)`。規則見 `G/M5UniverseGameTests.java:83-96`、`G/M5UniverseHold.java:239`、`:255`。
       - expectedDelta 是這個 test 新配置的宇宙數；
       - 完成時四個權威都已收斂；
       - fixture 的收尾要在 `complete` 之前完成。
     - gates.ps1 逐 test 要求恰一行 PASS 的 `M5_UNIVERSE_CATALOG_DELTA`（`:440-452`）。
     - 需要原生 checkpoint 的 test（例如含 `NativeEntry` 的 fixture）：
       - 照 M5 的慣例，方法名稱以 `_windows` 結尾，並在 `begin` 之前呼叫 `if (!NativeCheckpointCases.begin(context)) return;`（`G/M5UniverseGameTests.java:85-88`）；
       - **`NativeCheckpointCases.begin` 在 Windows 與 Linux 都會真的跑**（`S/README.md:215`），M5 run 的篩選也不看 `_windows` 字尾。所以這種 test 也會在擋合併的 Ubuntu M5 run 上跑。
       - `HomeEntry` 目前只在 Windows 的 M7 段跑過；放進 M5 run 就是第一次在 Linux 上跑（R1b Step0 要核）。
   - fixture 由 R1b 的 Step0 決定。不行時改放既有 M7 段（第 1b 點）。
   - **1b. fallback（M7 段）**：
     - 方法加在 `G/M7ExploreDepartureGameTests.java`（段 `ExploreEntry`），batch 是 `m7_home_<名稱>_windows`；
     - 只在 Windows、只在手動的重型 CI 跑；
     - 本機用 `S/m7-ci-gametest.ps1 -Platform Windows -Segment ExploreEntry -ExpectedHead (git rev-parse HEAD) -OutputRoot <root>`；
     - 在 note 記錄，並告訴使用者。
2. **附錄 A.3「艙門混用」的下一步**（使用者裁示第 2 題，選「改成請管理員處理（建議）」）：
   - 改成「這座艙的艙門有的開、有的關，玩家無法自己修好，請管理員處理。」
   - **2b（controller 的決定，不是使用者裁示）**：結構同時有艙門混用與其他缺項時，下一步也用這一句。理由是玩家修不了混用，補齊外殼也修不好。plan 確認時一併告訴使用者。
3. **lang 的 zh_tw 與 en_us 要在同一個 commit**：有 5 處 JUnit 斷言兩份語言檔的 key 集合完全相同（`J/chamber/ChamberStatusSignalTest.java:43`、`J/collapse/CollapseServiceTest.java:365`、`:384`、`:549`、`J/collapse/M7ExploreArrivalTest.java:72`）。
4. **成就要明寫 `"announce_to_chat": false` 與 `"show_toast": true`**：1.21 的 `announce_to_chat` 預設是 true（事實 §2.2）。G1 第 4 步和 G2 的「另一個世界」同時達成時，只有 G2 那一則會公告，這是預期行為。
5. **GameTest 的右鍵要走 `player.interactionManager.interactBlock`**（照 `G/M1ChamberGameTests.java:754-758` 的 `nativeUse`）。直接呼叫 `onUse` 的 helper 會繞過新的 `onUseWithItem`：
   - `useController`（`:931-935`）；
   - `M5GameTestSupport.interact`（`:1654-1656`）。
6. **指令路徑的例外不會讓伺服器 crash**：Brigadier 會接住，回原版的 `command.failed`。~~會 crash 的只有右鍵路徑。~~ 右鍵路徑也不會 crash，只記一則 FATAL log、玩家沒有回覆（第 22 點更正）。兩條路徑都走同一個接住例外的入口，V11 兩條各驗一次（R1a 驗指令、R2 驗右鍵）。
7. **玩家把聊天設成「隱藏」時，`sendMessage(text, false)` 不送**（事實 §1）。這是玩家自己的設定，F1 列進已知限制。
8. **投影艙一次查看會讀好幾次 catalog 檔**（事實 §5 第 9 點）：
   - 讀取只呼叫 `entryRoot` 一次，原艙的 `ChamberOriginAuthority` 由它組出；
   - `localPresence`、`entryStatus` 照用 gateway 的公開方法，各讀一次，和協調器每 20 ticks 的負載同級。
9. **`ChamberRegistryState.get` 在登記檔讀不了時直接丟例外**（`P/chamber/ChamberRegistryState.java:60-76`），不會回帶 `loadError()` 的 state。所以 spec 4.3 乙 1 在執行中幾乎走不到，由 C1 的 JUnit 涵蓋；執行中的例外由整段接住處理。（第 26 點更正：只有 IO 失敗時丟例外。）
10. **書頁**（事實 §10）：
    - 一頁最多畫 14 行，寬 114 px；中文字寬 9 px，每行 12 字；
    - 兩種語言的頁數相同；
    - 每頁要在 **13 行以內**，留 1 行餘裕。
    - 審查時用兩種字寬模擬：
      - zh_tw 是 6～9 行；
      - en_us（v0.1 的字句）是 10～14 行，第 8 頁剛好 14 行。附錄 B.6 已改短，D1 要重新模擬並記進報告。
11. **套件守門**：
    - `J/collapse/ChamberCollapseDependencyGuardTest.java:25-43` 掃 `P/chamber/**` 裡的 `dev.quantumchamber.collapse`。所以 port 放在 chamber，實作與節流放在 status。
    - `J/registry/M9BlockSettingsTest.java:125-136` 掃控制器檔案裡的 `ModItems`；原版 `Items.SPYGLASS` 沒問題。
12. **指令註冊**（事實 §6）：
    - status 套件另外 `dispatcher.register(literal("quantumchamber").then(literal("status")…))`，會併進同一個節點，不影響 journal。
    - owner 檢查自己寫：`source.getPlayer() != null && ((ServerCommandSourceAccessor) source).quantumchamber$output() == player`，失敗時送自己的 key。
13. **raycast**：
    - 寫法是 `player.raycast(player.getBlockInteractionRange(), 1.0f, false)`：tickDelta 用 1.0f 才是目前的朝向，第三個參數 false 表示不看流體；
    - 命中型別要是 `HitResult.Type.BLOCK`，方塊要是控制器。
    - **第 24 點補充**：不能直接用 `player.raycast`，改成遇到沒載入的區塊就停。
14. **兩句沒有大小的「這座」字句**（spec 附錄 A.1 沒有涵蓋；**plan 確認時先問使用者**，F1 再寫進 spec 修訂）：
    - 原艙的身分和登記不符（協調器的規則見第 15 點）時，沒有可用的大小：「這座：原艙，在{地方}」。
    - 投影艙同一位置有兩筆投影紀錄、讀不到等級時：「這座：投影艙，在 {宇宙代號}」。
15. **原艙身分規則照協調器**（`P/chamber/ChamberPowerCoordinator.java:123-125`）。下列任一成立就是身分不符（乙 3）：
    - 控制器有 UUID，但 `findOrigin` 沒有紀錄，或紀錄的 UUID 不同；
    - 有紀錄，但控制器沒有 UUID，或紀錄已拆除，或紀錄不是原艙。
    
    兩邊都沒有（控制器沒有 UUID、也沒有紀錄）才是「還沒登記」。不呼叫 `evaluateReadiness`：它會把身分不符歸成結構不完整，而且資料都另外讀得到（第 16 點）。
16. **不呼叫 `evaluateReadiness`／`evaluateEntryReadiness`**：
    - 結構與門：`ChamberDetector.validate` 的 `valid`、`sealed`、`failures`；
    - 人數與藥效：`new ChamberOccupantService().findParticipants(world, frame)`（實例方法）加 `hasStatusEffect`；
    - 啟用：登記紀錄。
17. **票的斷言要排除原版的暫時票**：
    - 讀方塊沒命中 chunk cache 時，原版會加一張 `ChunkTicketType.UNKNOWN` 暫時票，區塊已載入也加（javap `ServerChunkManager.getChunkFuture`）。
    - 所以「不取票」的斷言改成兩項：
      - 排除 `UNKNOWN` 之後，各類票前後相同；
      - 控制器周圍的 chunk 是否載入，前後相同。
    - V06 另外明寫：
      - `DepartureRootCheck.tickets(server) == 0`；
      - `DepartureRootCheckFixture.tickets(overworld)` 前後相同；
      - A 的 `homeChunks` 前後都沒有載入。
18. **spec 要求 plan Step0 核的兩點已結案**：
    - spec 5.1「舊世界背包已有合金，下次登入就達成第 1 步」：
      - 事實 §2.2 核到觸發呼叫；
      - 審查補核：`ScreenHandler.addSlot` 把 `trackedStacks` 的初值設成 `ItemStack.EMPTY`，`addListener` 會呼叫 `sendContentUpdates`，所以登入時每個非空的格子都會觸發；
      - 推論成立。
    - spec 第 10 節「合金 GameTest 的背包斷言」：事實 §7 已核，不受影響。
19. **控制器互動的回歸**：
    - 既有測試都沒拿望遠鏡（grep 0 筆）；
    - 不是望遠鏡時回 PASS，和原版的預設相同；
    - 所以 M7 段等既有測試不受影響。本機不跑 M7 段，交給合併前的重型 CI。

第 20～28 點來自 2026-12-18 的 Fable 獨立審查 1（報告 `.superpowers/sdd/2026-12-18-g1-chamber-status/fable-review-1.md`，不進 git；基準 `3396f864`，只讀碼與 javap）。controller 採用，結果如下。

20. **R1b 的 fixture：兩個候選都不用，改用 M5 run 現成的三個零件**（取代 Step0 第 2 點與第 1b 點的 fallback）：
    - 宇宙 U：`openOrigin` 加 `M5UniverseSupport.newCollapse(context, origin, hooks, true, List.of(), callback)`（`G/M5UniverseSupport.java:185`；前例 `G/M5UniverseProjectionGameTests.java:2486` 的 `resolvedUniverse`）。expectedDelta 是 1。
    - 原艙 A：`M5GameTestSupport.RemoteOrigin.open(context, new BlockPos(30403, 100, 30403), hooks)`（`G/M5GameTestSupport.java:790-838`）。
      - `whenRegistered` 之後，登記紀錄的電位是協調器自己寫的 POWERED。
      - 30003、30203 已被別案用掉，座標不能和別案重複。
    - 投影 B：
      - `forceProjectionChunks(universe, remote.frame, hooks)`（`:1079`）；
      - 照 `G/M5UniverseProjectionGameTests.java:3317-3327` 的 `completeProjection`，在新類別重寫那 8 行，不改 3,405 行的原檔；
      - 在 B 的控制器旁用 `ChamberProtectionService.get().authorizedMutation` 放紅石塊；
      - `ChamberControllerBlock.refreshState(universe, B 的控制器)`。一定要先 refresh：B 的 `instanceKind` 與 `wasPowered` 在這裡才寫入；
      - 前提斷言：`entryStatus == VERIFIED`。
    - 不用候選 (i) `HomeEntry` 的理由：
      - 它的 `fixtureSource` 會 `upgradeEnvelope()`，把 M5 run 共用的 catalog 中途升成 schema 2，影響後面每一案；
      - 它從沒在 Linux 跑過。
    - 不用候選 (ii) 原樣的理由：那座原艙有 session 列，B 會被判成 BUSY（甲 3），乙 9 不會出現。
    - 不需要原生 checkpoint、`_windows` 字尾、`NativeCheckpointCases.begin`；第 1b 點的 M7 段 fallback 不用。
    - 收尾：`hooks.release()`，再 `awaitConvergedThenComplete(context, 1, 20)`。
21. **V06、V07 合成一案，直接呼叫 `ChamberStatusService.report`**：
    - 一案兩段，斷言訊息寫明是哪一段：
      - 先 V07：A 斷電 → `refreshState(A)` → 斷言 `rootChunksLoaded` 為真 → 查看；
      - 再 V06：`remote.unload()` → 有界等待最多 200 ticks（前例 `door_reload`），條件是 A 的 `homeChunks` 全部 `getWorldChunk == null`（不用 `remote.unloaded()`，它只看 bunker 的 chunk）→ 查看。
    - 合併的理由：少一個宇宙與一次遠處地形產生。Ubuntu M5 步驟最近 5 次是 8 分 46 秒～11 分 40 秒，上限 15 分，餘裕不寬。
    - 查看用 `ChamberStatusService.report(player, universe, B 的控制器)`，玩家留在主世界：
      - U 的遠處是原始地形，raycast 可能被擋；
      - 把玩家傳過去會讓 U 產生一大片區塊；
      - 兩個入口由 R1a、R2 的案涵蓋。代價是這一案不經入口。
    - 玩家不站進 B 艙內，B 的協調器就不會出發。原本寫的「立刻打開 B 的門」拿掉。
22. **右鍵路徑的例外不會讓伺服器 crash**（更正第 6 點）：
    - 封包排到 server thread 執行。javap `ThreadExecutor.executeTask` 接住 `Exception`，只記一則 FATAL log；玩家沒有回覆，伺服器繼續跑。
    - 設計不變：整段接住，玩家才有回覆。
    - spec 2.1、D-14 的理由在 F1 修訂。
23. **R2 的 try 要包住節流**：
    - port 實作的最外層整段 try／catch（`RuntimeException`），涵蓋 `StatusClickThrottle.allow` 與 `report`；
    - catch 時照 R1a 第 3 點送 `error.unreadable`、記 WARN；
    - `onUseWithItem` 仍一律回 SUCCESS。
24. **指令的 raycast 不能載入區塊**（補第 13 點）：
    - `block_interaction_range` 屬性的上限是 64。`player.raycast` 沿線用的 `getBlockState` 會載入區塊；屬性被調大、伺服器視距又小時，會同步載入。
    - 改寫成小類別 `P/status/StatusRaycast`：
      - 用 `BlockView.raycast(start, end, context, …)` 的靜態走訪；
      - 每一格先核 `getChunkManager().getWorldChunk(x >> 4, z >> 4) != null`，沒載入就當沒打到並停止；
      - 已載入時照原版 `World.raycast` 判斷方塊形狀（`ShapeType.OUTLINE`、`FluidHandling.NONE`）。
    - 距離仍是 `getBlockInteractionRange()`。在玩家看得到的範圍內，結果和 `player.raycast` 相同。
    - F1 寫進 spec 3.1 的修訂。
25. **讀控制器的 block entity 不用 `world.getBlockEntity`**：
    - 它用 `CreationType.IMMEDIATE`，缺 block entity 時會當場建一個；區塊沒載入時也會載入。
    - 照 `SuperpositionSessionManager.localPresence` 的寫法：`getChunkManager().getWorldChunk(x >> 4, z >> 4)`，不為 null 時才 `chunk.getBlockEntity(pos)`。
26. **更正第 9 點**：
    - `ChamberRegistryState.get` 只有在 manager 回 null（IO、gzip 失敗）時才丟例外；
    - NBT 解得開但內容不合格時，回的是帶 `loadError()` 的 state；
    - 讀取先看 `loadError()` 再用 `registry()`（乙表已這樣排），結論不變。
27. **JAR 檢查的指令**（D1 實作時發現）：
    - 不要用 `pwsh -File … -Artifacts @(…)`：`-File` 不會把 `@(…)` 當陣列，第二個 JAR 會綁到 `-GameTestXml`；
    - 照 `.github/workflows/build.yml:763`，在 pwsh 裡直接執行 `& ./scripts/verification/m6-ci-gametest.ps1 -VerifyOnly -Artifacts @(Get-ChildItem build/libs -Filter '*.jar' | ForEach-Object FullName)`。
28. **F1 要寫進 spec 修訂與已知限制的事實**（審查題二，都不改設計）：
    - spec 2.2：查看會做兩處記憶體簿記，都是同步已經發生的事實，協調器每 20 ticks 也做：
      - 投影索引的退化同步（單向）；
      - catalog 的退避清除。
    - 已知限制：
      - 拿望遠鏡查看會觸發原版的 `item_used_on_block` 與 `any_block_use` 成就準則；
      - 在出生點保護範圍內，非管理員拿望遠鏡右鍵不會有報告，指令仍可用；
      - 用其他模組隱身的玩家會算進艙內人數。

## D1：資料檔與字句（低風險，一席審查）

### 改動

1. **lang**（`R/assets/quantumchamber/lang/zh_tw.json`、`en_us.json`，同一個 commit）：新增附錄 B 的全部 key。zh_tw 照 spec 附錄 A，加上讀碼勘誤第 2、14 點；en_us 照附錄 B。
2. **成就**（`R/data/quantumchamber/advancement/guide/`），照事實 §2.3 的範本：
   - `basics.json`：分頁根。
     - 準則：`inventory_changed` 拿到 `quantumchamber:adaptive_alloy`；
     - `rewards.loot` 是 `["quantumchamber:guide/manual"]`；
     - 圖示用合金，背景 `minecraft:textures/gui/advancements/backgrounds/stone.png`。
   - `controller.json`：parent 是 `quantumchamber:guide/basics`；`placed_block` 加 `block_state_property` 指定 `quantumchamber:chamber_controller`。
   - `quantum_state.json`：parent 是 `quantumchamber:guide/controller`；`effects_changed`，effects 是 `{"quantumchamber:quantum_state": {}}`；圖示用 `minecraft:potion`。
   - `first_crossing.json`：parent 是 `quantumchamber:guide/quantum_state`；`quantumchamber:exploration` 的 `event: arrival`（照抄 `R/data/quantumchamber/advancement/exploration/another_world.json:3-10`）。
   - 每個的 `display` 都明寫 `"frame": "task"`、`"show_toast": true`、`"announce_to_chat": false`。
3. **戰利品表** `R/data/quantumchamber/loot_table/guide/manual.json`，照事實 §2.3：
   - `type` 是 `minecraft:advancement_reward`；
   - `set_written_book_pages`：`mode: replace_all`，8 頁；
   - `set_book_cover`：只給 `author: QuantumChamber`；
   - `set_name`：`target: custom_name`，`italic: false`。

### 測試

- JUnit `J/status/G1LangTest.java`（V03）：
  - 附錄 B 的每個 key 在兩份檔都有，三個新前綴的 key 集合在兩份檔相同；
  - 成就與戰利品表 JSON 裡的 `"translate"` key 都存在於兩份檔。
- GameTest `G/G1GuideGameTests.java`（default run，每案獨立 batch，範本 `G/ExplorationCommandGameTests.java`；在 testmod `fabric.mod.json` 註冊）。V10：
  - `guide_advancements_and_manual_load`：
    - 4 個成就都在；
    - 靜態斷言比照 `G/ExplorationJournalGameTests.java:76-93`：`shouldShowToast()` 為 true、`shouldAnnounceToChat()` 為 false、parent 鏈、根有背景；
    - 戰利品表不是 `LootTable.EMPTY`。
  - `guide_root_gives_manual`：`ConnectedGameTestPlayer` 拿到合金，等下一個 tick：
    - 第 1 步完成；
    - 背包有 1 本 `minecraft:written_book`；
    - `CUSTOM_NAME` 是書名 key 的 translatable；
    - 8 頁依序是附錄 B.6 的 key。
  - `guide_manual_drops_when_full`：
    - 背包 36 格塞滿（前例 `G/M7ExploreTripGameTests.java:1024-1025`）；
    - `advancement grant <名字> only quantumchamber:guide/basics`；
    - 同一個 tick 讀腳邊的 `ItemEntity`，有 1 本書。

### 驗證

- `.\gradlew.bat test`；
- `pwsh -NoProfile -File S/gates.ps1 -Mode GameTest -Label d1-default`；
- JAR 檢查：
  - `S/m6-ci-gametest.ps1 -VerifyOnly -Artifacts @(Get-ChildItem build/libs -Filter '*.jar' | ForEach-Object FullName)`；
  - 另外列 JAR 內容，核 4 個成就、戰利品表與兩份 lang 都在。
- 書頁行數模擬（讀碼勘誤第 10 點），寫進報告。

### 審查

一席：
- 字句和 spec 附錄 A 一致（加讀碼勘誤第 2、14 點）；
- en_us 意思和 zh_tw 相同，每頁 13 行以內；
- JSON 能載入；
- `announce_to_chat` 是 false。

## C1：組報告（純函式，低風險，一席審查）

### 改動

新套件 `P/status/`：

1. `ChamberStatusSnapshot`：record，只放組報告需要的事實，不放世界物件。
   ```java
   record ChamberStatusSnapshot(
       Kind kind,                    // ORIGIN、ORIGIN_UNREGISTERED、PROJECTION、UNRECOGNIZED、CORRIDOR_ENTRANCE
       Optional<ChamberTier> size,   // 空：沒有大小（讀碼勘誤第 14 點）
       Place place,                  // HOME_WORLD、NETHER、END、UNIVERSE
       Optional<String> universeCode,
       boolean powered,              // block entity 快取
       Optional<Boolean> enabled,    // 只有已登記、身分相符的原艙
       Structure structure,          // COMPLETE、INCOMPLETE、UNKNOWN
       Set<Fault> faults,            // SHELL、BULKHEAD、MIXED
       Lamp lamp, int comparator,
       Optional<Root> root,          // 只有 PROJECTION
       Activity activity,            // NONE、TRIP、OTHER_END_BUSY、PASSAGE、SEALED
       boolean ready,                // ChamberState READY
       Optional<StartRejection> lastRejection,
       Set<Blocker> blockers,        // spec 4.3 乙表 1～13
       int occupants, int withoutEffect, boolean doorOpen)
   ```
   - `Root` 是 sealed 介面，有三種：
     - `Checked(RootStatus)`；
     - `Unloaded(LastPower, boolean enabled)`，`LastPower` 有 POWERED、OFF、RETURNING、UNKNOWN；
     - `Unknown`。
   - 欄位名稱與型別可以調整，但不能加 spec 沒有的資訊（座標、UUID）。
2. `ChamberStatusReport.compose(ChamberStatusSnapshot) → List<Text>`：純函式，照 spec 4.1～4.4。
   - 行的順序：標題、這座、供電、燈號、原艙（只有投影艙）、出發、下一步（只在「還不行」）、註記。
   - `UNRECOGNIZED`：標題加這座、供電、燈號三行。`CORRIDOR_ENTRANCE`：只有一行。
   - 「出發」行：
     - 甲：依 `activity` 與 `ready`；
     - 乙：依 `Blocker` 的順序，最多 3 個，「下一步」對第一個；
     - 丙：依 `occupants`、`withoutEffect`、`doorOpen`；
     - 丁：`structure == UNKNOWN` 時，甲以外都不判斷。
   - 乙 5 的下一步有三種：
     - 原艙的結構有 MIXED：用 `advice.mixed`（讀碼勘誤第 2 點）；
     - 原艙缺外殼或艙門：用 `advice.structure`；
     - 投影艙：用 `advice.projection_structure`。
   - 乙 9 的四種原因由 `Root.Checked` 的 LOW、DISABLED、INVALID_STRUCTURE、IDENTITY_MISMATCH 決定，在 reader 裡轉成 blocker。
   - 註記：
     - `Root.Unloaded` 時加「原艙沒載入」；但丙的 `depart.soon_root` 已經寫了檢查原艙，就不另加；
     - `place` 是 NETHER 或 END 時加「只有原版主世界…」。
   - 分隔符用 key（`separator.list`、`separator.reason`）。

### 測試

JUnit `J/status/ChamberStatusReportTest.java`：

- V01：spec 9.1 V01 列的每一組快照，加上讀碼勘誤第 14 點的兩種沒有大小的情況。斷言行數與每行的 key、參數（用 `TranslatableTextContent` 讀 key 與 args，不比對中文）。
- V02：
  - 4 個以上 blocker 時列順序最前的 3 個，「下一步」對第一個；
  - 只差進艙、喝藥、關門時是「可以出發」；
  - 甲成立時不看乙；
  - 丁成立時不看乙與丙；
  - 結構同時有 MIXED 與 SHELL 時，下一步是 `advice.mixed`。
- compose 用到的每個 key 都存在於 D1 的兩份 lang 檔。

### 驗證

`.\gradlew.bat test`。

### 審查

一席：甲乙丙丁、乙表順序、三種乙 5、三種「要親手開關門」、註記的互斥，和 spec 4.3、附錄 A 一致。

## R1a：原艙的讀取與指令（高風險，兩席審查＋定向負控）

### 改動

1. **新增的公開純讀方法**（spec 第 7 節；都不放進保護檔，事實 §5）：
   - `P/chamber/ChamberRegistry.java`：`public Optional<UUID> overlappingStandard(DimensionRole role, ChamberFrame frame)`，回 `overlapping(role, ChamberTierGeometry.bounds(frame, ChamberTier.STANDARD), null)`。不讀方塊。
   - `P/chamber/StartRejectionNotices.java`：`public static Optional<StartRejection> lastCategory(ServerWorld, BlockPos)`。不清除、不送訊息（事實 §5 第 3 點）。
   - `P/exploration/UniverseCodeLookup.java`（新的公開小類別）：`Optional<String> codeOf(MinecraftServer, RegistryKey<World>)`，內容是 `UniverseRegistryState.findByWorldKey` 加 `UniverseShortCodes.codes(catalogOrdinals(server))`。R1b 才用到，但放在這片一起審。
2. **讀取** `P/status/ChamberStatusReader.java`（原艙部分）：
   - 走廊入口：`SessionSpaceProtection.isProtected` → `CORRIDOR_ENTRANCE`。不呼叫 `SessionEntranceDoorService.tryToggle`。
   - 世界：`DimensionRole.fromVanillaKey` 有值時是原版的世界。
     - 用 `findOrigin` 與控制器的 UUID 照讀碼勘誤第 15 點分出：已登記、還沒登記、身分不符（乙 3）。
     - 平行宇宙裡的控制器交給 R1b；R1b 完成之前回 `UNRECOGNIZED`。
   - 結構：
     - 先確認 7×7×7 本體的區塊都已載入（`world.getChunkManager().getWorldChunk(x, z) != null`）；
     - 載入了才呼叫 `ChamberDetector.validate`，沒載入就是 `Structure.UNKNOWN`。
   - 乙表的來源：

     | 乙 | 來源 |
     |---|---|
     | 1 | 登記檔的 `loadError()` |
     | 3 | 讀碼勘誤第 15 點 |
     | 5 | `validate` 的 `failures` |
     | 6 | `overlappingStandard`，只在還沒登記時算 |
     | 7 | `wasPowered()` |
     | 8 | 登記紀錄的 `enabled` |
     | 10 | `activationBlocked()` |
     | 11 | `rearmRequiresPlayerClose()` |
     | 13 | 原艙的 `candidateRetryRequiresLow()` |

     投影艙的 2、4、9、12 在 R1b。
   - 丙：`validate` 的 `sealed`；`new ChamberOccupantService().findParticipants(world, frame)` 加 `hasStatusEffect(ModEffects 的量子態)`。
   - 甲：
     - `ChamberSessions.localPresence`；
     - `permanentlySealedOnly(server, 自己的 UUID)`；
     - `ChamberState` READY；
     - `StartRejectionNotices.lastCategory`。
   - 燈號讀方塊狀態 `LAMP`，比較器用 `ChamberStatusSignal.forState(chamberState)`。
   - 控制器的 block entity 照讀碼勘誤第 25 點讀，不用 `world.getBlockEntity`。
   - package-private 的替換點（V11 用，照 `DepartureRootCheck` 的 `Backend`，事實 §4）：`interface Reader`、`static Reader reader = NATIVE`、`static void readerForTest(Reader)`。
3. **入口** `P/status/ChamberStatusService.java`：
   - `report(ServerPlayerEntity player, ServerWorld world, BlockPos controller)`：讀取、組報告、逐行 `player.sendMessage(line, false)`。
   - 整段 try／catch（`RuntimeException`）：
     - 改送一行 `error.unreadable`；
     - 記 WARN，同一個例外類別只記一次，`SERVER_STOPPED` 清空（前例 `P/exploration/ExplorationCommands.java:48-49`、`:176-181`）。
4. **指令** `P/status/StatusCommands.java`：
   - owner 檢查照讀碼勘誤第 12 點，失敗時 `sendError(error.owner)`；
   - 旁觀者，或 raycast（讀碼勘誤第 13、24 點，`P/status/StatusRaycast`）沒打到控制器：`sendError(error.target)`；
   - 打到時呼叫 `ChamberStatusService.report`。
5. **初始化** `P/status/StatusModule.initialize()`：註冊指令與 `SERVER_STOPPED`，由 `P/QuantumSuperpositionMod.java` 的 `onInitialize` 呼叫（放在 `ExplorationCommands.initialize()` 旁邊）。

### 測試

GameTest `G/G1StatusGameTests.java`（default run，每案獨立 batch；在 testmod `fabric.mod.json` 註冊）：

- **原艙的佈置**：
  - `ChamberGameTestBuilder.build(context, open, Direction.NORTH, false)`；
  - 在 `CONTROLLER.up()` 放紅石塊；
  - 呼叫 `ChamberControllerBlock.refreshState`，讓協調器自己登記（`P/chamber/ChamberPowerCoordinator.java:135-147`）；
  - 斷言登記檔有紀錄、狀態是 IDLE。
  - 不用 `attemptArm`：它只在就緒時登記。
- 玩家用 `ConnectedGameTestPlayer`，站在門外看著控制器。
- V05：
  - `status_command_matches_report`：看著控制器執行指令，聊天欄的行與 key 正確（原艙，可以出發，還差進艙與關門）。
  - `status_command_ignores_feedback_gamerule`：`sendCommandFeedback=false` 時報告照樣出現。gamerule 在 finally 還原（Step0 第 3 點）。
  - `status_command_needs_target`：看著地板執行，回 `error.target`。
  - `status_command_owner_only`：`/execute as` 別人，回 `error.owner`。
  - `status_command_uses_player_view`：用 `/execute positioned … rotated … run quantumchamber status`，從看不到控制器的位置執行，以玩家本身的視線為準；玩家看著控制器時回報告。
- V04 用指令入口驗一次，`status_command_changes_nothing`。同一個 tick 前後比較，這些都不變：
  - 門、`ChamberState`、有沒有電、`LAMP`、比較器、重試記號、要親手開關門；
  - 排除 `UNKNOWN` 之後的各類票，以及控制器周圍 chunk 的載入狀態（讀碼勘誤第 17 點）。
- `status_reports_identity_mismatch`：登記好之後 `controller.setChamberUuid(UUID.randomUUID())`。報告的第 2 行是「這座：原艙，在原本世界」，「出發」行有乙 3，結構欄是「完整」。
- V11 指令路徑，`status_command_survives_reader_failure`：
  - testmod 的 `T/status/ChamberStatusReaderFixture.java`（同 package，名稱不含 Probe）把 reader 換成丟例外的；
  - 回一行 `error.unreadable`，不是原版的 `command.failed`；
  - finally 還原。

### 定向負控（commit 之後由驗證子代理跑，用 `-Dquantumchamber.gametest.onlyBatches` 只跑相關 batch，預期紅燈，跑完用 Edit 還原）

- NC2：拿掉 `ChamberStatusService` 的 try／catch → `status_command_survives_reader_failure` 紅（回的是 `command.failed`）。

### 驗證

- `.\gradlew.bat test`；
- `gates.ps1 -Mode GameTest -Label r1a-default`；
- JAR 檢查（同 D1 的指令）。

### 審查

兩席：
- 規格席：spec 4.2、4.3 的每一欄與來源，含上面的乙表來源對照；
- 技術席：
  - 純讀與副作用：逐一核每個呼叫都在白名單；
  - 區塊載入的檢查；
  - 例外接住的範圍；
  - 新增的公開方法真的純讀，而且不在保護檔。

## R1b：投影艙的原艙行（高風險，兩席審查＋定向負控）

### Step 0（R1b 開工時，controller 做，結果記在 note）

1. 重核本計畫引用的行號，含讀碼勘誤第 20、21 點引用的行號（30403 沒被別案用掉：grep `new BlockPos\(30`）。
2. fixture 已由讀碼勘誤第 20、21 點決定（v0.3 的兩個候選與 M7 段 fallback 不用）。Ubuntu M5 步驟的 15 分鐘時限（`.github/workflows/build.yml:674`）以分支 push 之後的 Ubuntu M5 耗時為準；超過或逼近上限時停下來報告，不放寬時限。
3. gamerule 的切換寫法（R1a 用）：`world.getGameRules().get(GameRules.SEND_COMMAND_FEEDBACK).set(false, server)`，finally 還原。

### 改動

1. **新增的公開純讀方法**：
   - `P/collapse/ProjectionProtectionIndex.java`：`public static Optional<ChamberTier> projectionTier(MinecraftServer, RegistryKey<World>, BlockPos)`。
     - 比照 `projectionControllerAt`（`:193-197`）用 `INSTANCES.get(server)`，沒有索引時回空，不呼叫會在 SERVER_STARTED 之前丟例外的 `get`；
     - 同一個位置有兩筆時，`uniqueSite` 回空，大小就是空（讀碼勘誤第 14 點）。
   - `P/collapse/HomeEndpointAuthority.java`：`public static boolean rootChunksLoaded(MinecraftServer, ChamberOriginAuthority)`，用和 `checkRoot` 同一組 `homeChunks` 判斷（`:137-138`）。
2. **讀取**（平行宇宙的控制器）：
   - `ProjectionProtectionIndex.projectionControllerAt` 為真時是 `PROJECTION`，否則是 `UNRECOGNIZED`。
   - 大小：`projectionTier`。
   - 地方：`UniverseCodeLookup.codeOf`。在呼叫端接住例外，改成空，顯示 `place.universe`（spec 4.2：讀不到代號時寫「平行宇宙」）。
   - 原艙行的判斷順序：
     1. `entryRoot` 為空，或 `entryStatus` 是 UNVERIFIED：`Root.Unknown`，加乙 4。
     2. `entryStatus` 是 DEAD：`Root.Checked(DESTROYED)`，加乙 2。
     3. `!rootChunksLoaded`：`Root.Unloaded`，用登記紀錄 `records().get(endpoint.chamberUuid())` 的 `powerState`、`enabled`；沒有這筆紀錄時是 `Root.Unknown`。
     4. 其他：`checkRoot(server, root, true)`。
        - 回 UNKNOWN 時是 `Root.Unknown`；
        - 回 LOW、DISABLED、INVALID_STRUCTURE、IDENTITY_MISMATCH 時，加乙 9 的對應原因。
   - 原艙的 `ChamberOriginAuthority` 由 `entryRoot` 的 endpoint 組出（照 `root(endpoint)`，事實 §5 第 7 點），`entryRoot` 只呼叫一次。
   - 乙 12：投影艙的 `candidateRetryRequiresLow()`。
   - 永久封存：`permanentlySealedOnly(server, 原艙的 UUID)`。

### 測試

GameTest `G/G1ProjectionStatusGameTests.java`：
- M5 run，batch `m5_universe_g1_<名稱>`，`begin` 的名稱等於方法名稱；
- 加進 `S/gates.ps1` 的 `$M5RunClasses` 與 `S/README.md` 的類別清單；
- 在 testmod `fabric.mod.json` 註冊。

fixture 照讀碼勘誤第 20 點；V06、V07 合成一案 `projection_status_reads_root_without_loading`，查看直接呼叫 `ChamberStatusService.report`（第 21 點）。玩家不站進 B 艙內。

- 第一段 V07：
  - A 斷電並 `refreshState(A)`，A 已載入但沒電；
  - 查看之前斷言 A 的 `homeChunks`（含 ±2 chunk 與供電鄰域）都已載入，也就是 `rootChunksLoaded` 為真；不然讀取會走「沒載入」那條；
  - 報告有「原艙：沒有供電」與乙 9 的「原艙沒有供電」；
  - B 的重試記號不變，`StartRejectionNotices.lastCategory` 不變。
- 第二段 V06：
  - `remote.unload()`，有界等待 A 的 `homeChunks` 全部沒載入（第 21 點）；
  - 報告有「目前沒有載入，最後記錄…」與註記；
  - 斷言照讀碼勘誤第 17 點：`DepartureRootCheck.tickets(server) == 0`、root_check 票前後相同、A 的 `homeChunks` 前後都沒有載入。

### 定向負控（commit 之後）

- NC1：讀取改呼叫 `DepartureRootCheck.check`，取代 `rootChunksLoaded`＋`checkRoot` → V06 紅（root_check 票或 A 的區塊載入）。

### 驗證

- `.\gradlew.bat test`；
- `gates.ps1 -Mode M5GameTest -Label r1b-m5`；fallback 時改跑 `m7-ci-gametest.ps1 -Segment ExploreEntry`；
- `gates.ps1 -Mode GameTest -Label r1b-default`（default run 的 G1 類別不受影響）；
- JAR 檢查。

### 審查

兩席：
- 規格席：spec 4.2 第 5 點、4.3 乙 2、4、9、12，原艙行的判斷順序；
- 技術席：
  - 原艙沒載入時真的不載入、不取票；
  - catalog 讀取次數；
  - M5 run 的規則（begin、complete、增量、`_windows`）；
  - 新增的公開方法不在保護檔。

## R2：望遠鏡入口與節流（高風險，兩席審查＋定向負控）

### 改動

1. **port** `P/chamber/ChamberStatusPort.java`：
   - functional interface `void click(ServerPlayerEntity, ServerWorld, BlockPos)`，加 static 的 `install`、`get`；預設什麼都不做。
   - 由 `StatusModule.initialize()` 安裝 status 的實作：節流之後呼叫 `ChamberStatusService.report`。
   - chamber 套件不 import status 與 collapse（讀碼勘誤第 11 點）。
2. **節流** `P/status/StatusClickThrottle.java`（spec 第 7 節：放在 status）：
   - `allow(player, world, pos)`：同一位玩家對同一座控制器，20 ticks 內回 false；
   - 只存玩家 UUID、維度 key、座標與 tick；
   - `SERVER_STOPPED` 清空；`ServerPlayConnectionEvents.DISCONNECT` 移除該玩家；兩個事件由 `StatusModule.initialize()` 註冊。
3. **控制器** `P/chamber/ChamberControllerBlock.java` 覆寫 `onUseWithItem`（事實 §1；審查以 javap 核過可以編譯）：
   ```java
   @Override
   protected ItemActionResult onUseWithItem(ItemStack stack, BlockState state, World world, BlockPos pos,
                                            PlayerEntity player, Hand hand, BlockHitResult hit) {
       if (hand != Hand.MAIN_HAND || !stack.isOf(Items.SPYGLASS) || player.isSneaking()) {
           return ItemActionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
       }
       if (world.isClient) return ItemActionResult.SUCCESS;
       if (world instanceof ServerWorld serverWorld && player instanceof ServerPlayerEntity serverPlayer
               && !player.isSpectator()) {
           ChamberStatusPort.get().click(serverPlayer, serverWorld, pos);
       }
       return ItemActionResult.SUCCESS;
   }
   ```
   - 主手以外、不是望遠鏡、蹲下：照舊交給 `onUse`。蹲下時原版不會呼叫這個方法，這裡只是防禦。
   - 走廊入口艙也走這裡：讀取的 `CORRIDOR_ENTRANCE` 只有一行，不呼叫 `tryToggle`。
   - port 的實作在最外層整段接住例外，包含節流（讀碼勘誤第 23 點），這裡不另外包。

### 測試

GameTest `G/G1SpyglassGameTests.java`（default run，每案獨立 batch；在 testmod `fabric.mod.json` 註冊）。右鍵一律用 `interactBlock`（讀碼勘誤第 5 點）；原艙的佈置同 R1a。

- V04 `spyglass_reports_and_changes_nothing`：
  - 主手望遠鏡右鍵原艙控制器，`interactBlock` 的回傳 `isAccepted()` 為真，聊天欄收到報告；
  - 同一個 tick 前後比較，和 R1a 的 V04 相同那一組都不變。
- `spyglass_matches_command`：同一個狀態下，望遠鏡與指令的報告逐行相等（spec D-1）。
- V08 `spyglass_throttles_within_one_second`：
  - 20 ticks 內右鍵兩次只收到一份報告，兩次門都不動；
  - 第 21 tick 再右鍵收到第二份；
  - 指令連打兩次收到兩份。
- V09 回歸：
  - `stick_still_toggles_door`：主手木棍右鍵，門開關。
  - `empty_sneak_still_toggles_enabled`：雙手空手蹲下右鍵，啟用切換。
  - `offhand_spyglass_main_hand_toggles_door`：主手空手、副手望遠鏡。
    - (a) `MAIN_HAND` 互動：門切換、沒有報告；
    - (b) 再明確送一次 `OFF_HAND` 互動：沒有報告、門不動。
  - `sneak_spyglass_does_nothing`：蹲下、主手望遠鏡右鍵，不切換啟用、門不動、沒有報告。
- V11 右鍵路徑 `spyglass_survives_reader_failure`：
  - 用 R1a 的 fixture 換成丟例外的 reader；
  - 右鍵：玩家收到 `error.unreadable`，伺服器不出錯，門不動。
- V12 `spyglass_during_trip_keeps_trip`：
  - 開頭 `if (!NativeCheckpointCases.begin(context)) return;`（比照 `G/M2CorridorGameTests.java:50`）；
  - 照 `NativeEntry`（`:2520-2569`）開真的旅程；
  - 艙外的 `operator` 主手望遠鏡右鍵原艙控制器：旅程沒有結束（`localPresence` 不變）、門不動、報告寫「旅程進行中」；
  - 結尾用 `trustedTeardown` 收尾。
- `spyglass_on_corridor_entrance`：參與者在走廊裡拿望遠鏡右鍵入口艙的控制器，回一行 `corridor`，入口門不變。和 V12 同一個 fixture，可以合併成同一案。

### 定向負控（commit 之後）

- NC5：`onUseWithItem` 一律回 `PASS_TO_DEFAULT_BLOCK_INTERACTION` → V04 紅（門被切換；旅程中點控制器會結束旅程）。
- NC8：拿掉 `ChamberStatusService` 的 try／catch → `spyglass_survives_reader_failure` 紅（例外傳回測試）。

### 驗證

- `.\gradlew.bat test`；
- `gates.ps1 -Mode GameTest -Label r2-default`；
- JAR 檢查。
- 既有的控制器互動測試不受影響（讀碼勘誤第 19 點），本機不跑 M7 段，交給合併前的重型 CI。

### 審查

兩席：
- 規格席：spec 3.2、3.3、第 13 節第 2～5、16 點；
- 技術席：
  - 原版互動順序（主手、蹲下、client 端）；
  - 例外不外洩；
  - 節流的記憶體與清除；
  - chamber 套件守門；
  - 會不會影響其他模組的物品與走廊入口。

## F1：文件、版本、重型 CI、人工 smoke（一席審查）

1. README（事實 §8）：
   - 快速上手第 5 步之後加「查看狀態」一步；
   - `:151`、`:154`、`:169`、`:178`、`:225`、`:334` 這幾處「點 Controller」的說法，補「拿望遠鏡查看不算」；
   - 新增一節「查看艙的狀態與新手指引」（放在 G2 節之後），寫玩家看得到的規則與 spec 第 11 節的已知限制，加上讀碼勘誤第 7 點。
2. spec 文末加修訂：
   - 讀碼勘誤第 1、2 點（使用者裁示）；
   - 第 3、4、7 點；
   - 第 14、15 點：兩句沒有大小的字句，以及身分規則照協調器；
   - 實作期間的其他偏離。
   
   **改到玩家看得到的行為或縮小驗收的修訂（例如第 14 點的兩句字句），依 AGENTS 紅線要先問使用者，併進合併前的終稿問題。**
3. 本任務 note 記錄：核心玩法設計文件的 G1 第二層，本任務用聊天欄報告實作，設計文件不改（spec 第 12 節）。
4. CHANGELOG 新版本段、`gradle.properties` 的 `mod_version`：版本號與發行與否先問使用者。
5. AGENTS「目前接手入口」更新；記憶更新。
6. 重型 CI：
   - 在分支手動 dispatch：`gh workflow run build.yml --ref codex/g1-chamber-status -f run_heavy_probes=true`，各 job 綠；
   - dispatch 前 `Get-Date`；
   - 等結果用每 5 分鐘一次的輪詢，不要同時開兩個 `gh run watch`。
7. 人工 smoke（spec 9.2）：先用 AskUserQuestion 問使用者要不要做、由誰做。
8. 合併 main、tag、Release、工作樹退役：一律先問使用者，給終稿。

## 自我檢查

- spec 每個驗收編號都有落點：
  - V01、V02：C1；V03、V10：D1；
  - V04：R1a 用指令入口、R2 用右鍵入口；
  - V05：R1a；V06、V07：R1b；
  - V08、V09、V12：R2；
  - V11：R1a 指令、R2 右鍵。
- spec 第 7 節的新增純讀方法共 5 個：R1a 三個、R1b 兩個。
- 保護檔、M7 T4 檔、`build.yml` 都不改；不新增存檔欄位；不新增 CI 段。`S/gates.ps1` 只在 R1b 加 M5 run 的類別清單（讀碼勘誤第 1 點）。
- 高風險片（R1a、R1b、R2）兩席審查加定向負控。負控只守核心分支（AGENTS），共 4 項：
  - NC1：查看不取票、不載入；
  - NC2、NC8：例外不外洩，右鍵路徑會 crash 伺服器；
  - NC5：門不被切換，旅程中會結束旅程。
- 低風險片（D1、C1）一席審查。
- 片的順序：D1 → C1 → R1a → R1b → R2 → F1。
  - C1 用 D1 的 key；
  - R1a 用 C1 的 compose；
  - R1b 擴充 R1a 的 reader；
  - R2 用 R1a 的 service。

## 附錄 B：lang key 與 en_us

zh_tw 的字句照 spec 附錄 A，另外：
- 第 5 列「艙門混用」改成讀碼勘誤第 2 點；
- 加讀碼勘誤第 14 點的兩句；
- 分隔符：`separator.list` 是 `"、"`，`separator.reason` 是 `"；"`。

key 名稱如下，`%s` 依序是程式填的值。實作者可以在不改字句的前提下調整分組，但 V03 要涵蓋全部 key。en_us 的字串以 JSON 寫法為準（含引號，看得出尾端的空白）。

### B.1 報告的固定行（前綴 `message.quantumchamber.status.`）

| key | en_us |
|---|---|
| `title` | "=== Quantum Chamber Status ===" |
| `this.origin` | "This: origin chamber, %s, in %s" |
| `this.origin_unsized` | "This: origin chamber, in %s" |
| `this.origin_unregistered` | "This: origin chamber, not registered yet (it registers the first time it has power and a complete structure), in %s" |
| `this.projection` | "This: projection chamber, %s, in %s" |
| `this.projection_unsized` | "This: projection chamber, in %s" |
| `this.unrecognized` | "This: unrecognized chamber (not a projection of any origin chamber)" |
| `size.standard` | "7×7×7" |
| `size.advanced` | "advanced 11×11×11" |
| `place.home_world` | "the home world" |
| `place.nether` | "the Nether" |
| `place.end` | "the End" |
| `place.universe` | "a parallel universe" |
| `power.origin` | "Power: %s  Enabled: %s  Structure: %s" |
| `power.other` | "Power: %s  Structure: %s" |
| `powered.yes` | "on" |
| `powered.no` | "off" |
| `enabled.yes` | "yes" |
| `enabled.no` | "no" |
| `structure.complete` | "complete" |
| `structure.incomplete` | "incomplete (%s)" |
| `structure.unknown` | "unknown (some chunks are not loaded)" |
| `fault.shell` | "shell incomplete" |
| `fault.bulkhead` | "doors incomplete" |
| `fault.mixed` | "doors mixed open and closed" |
| `lamp` | "Lamp: %s (comparator %s)" |
| `lamp.off` | "off" |
| `lamp.idle` | "standby" |
| `lamp.ready` | "ready" |
| `lamp.trip` | "trip in progress" |
| `lamp.passage` | "passage open" |
| `lamp.dead` | "Dead Chamber" |
| `corridor` | "This is the entrance chamber of a quantum corridor, managed by the trip." |
| `separator.list` | ", " |
| `separator.reason` | "; " |

zh_tw 的 `this.origin_unsized` 是「這座：原艙，在%s」，`this.projection_unsized` 是「這座：投影艙，在 %s」。

### B.2 原艙行

| key | en_us |
|---|---|
| `root.ready` | "Origin: OK (powered, enabled, complete)" |
| `root.low` | "Origin: no power" |
| `root.disabled` | "Origin: disabled" |
| `root.invalid` | "Origin: structure incomplete" |
| `root.destroyed` | "Origin: removed" |
| `root.identity` | "Origin: identity does not match" |
| `root.unloaded` | "Origin: not loaded right now; last record: %s, %s" |
| `root.unknown` | "Origin: cannot be confirmed" |
| `last.powered` | "powered" |
| `last.off` | "unpowered" |
| `last.returning` | "return protection" |
| `last.unknown` | "unknown" |
| `last.enabled` | "enabled" |
| `last.disabled` | "disabled" |

### B.3 「出發」行、原因、下一步、步驟、註記

| key | en_us |
|---|---|
| `depart.sealed` | "Departure: a trip from this chamber is permanently sealed; ask an admin to check the server log." |
| `depart.passage` | "Departure: the passage is open; only this trip's participants can walk through." |
| `depart.trip` | "Departure: a trip is in progress." |
| `depart.busy` | "Departure: the other end of this chamber has a trip in progress." |
| `depart.ready_notice` | "Departure: all conditions met; latest notice: \"%s\"" |
| `depart.ready` | "Departure: all conditions met, departing." |
| `depart.blocked` | "Departure: not yet: %s" |
| `depart.can` | "Departure: you can depart; still needed: %s" |
| `depart.soon` | "Departure: all conditions met; departing within about 1 second." |
| `depart.soon_root` | "Departure: all conditions met; the origin chamber will be checked first (up to about 10 seconds)." |
| `depart.unknown` | "Departure: cannot be determined (some of this chamber's chunks are not loaded)." |
| `next` | "Next: %s" |
| `reason.registry` | "chamber data could not be read" |
| `reason.dead` | "the origin chamber was removed; this projection chamber can no longer depart" |
| `reason.identity` | "the controller's identity does not match the registry" |
| `reason.entry_unverified` | "this projection chamber's identity cannot be confirmed" |
| `reason.structure` | "structure incomplete (%s)" |
| `reason.overlap` | "it overlaps another chamber and cannot register" |
| `reason.unpowered` | "no power" |
| `reason.disabled` | "disabled" |
| `reason.root_unpowered` | "the origin chamber has no power" |
| `reason.root_disabled` | "the origin chamber is disabled" |
| `reason.root_invalid` | "the origin chamber's structure is incomplete" |
| `reason.root_identity` | "the origin chamber's identity does not match" |
| `reason.door_fault` | "door transaction failure; new starts are blocked" |
| `reason.rearm` | "open and close the door by hand once first" |
| `reason.entry_retry` | "departure was rejected; open and close the door by hand to check again" |
| `reason.origin_retry` | "the last departure was rejected; cut and restore power once first" |
| `advice.admin` | "Ask an admin to check the server log." |
| `advice.dead` | "Rebuild a chamber at the origin's exact position and facing; once the new chamber has visited this universe, this projection chamber can depart again." |
| `advice.structure` | "Complete the 7×7×7 alloy shell and the 5×5 doors in the middle of the front." |
| `advice.mixed` | "Some of this chamber's doors are open and some are closed; players cannot fix this themselves, so ask an admin." |
| `advice.projection_structure` | "Projection blocks cannot be placed or mined in a parallel universe; ask an admin to check the server log." |
| `advice.overlap` | "Move this chamber, or remove the overlapping one." |
| `advice.unpowered` | "Connect a redstone power source next to the controller, such as a lever or a redstone block." |
| `advice.disabled` | "Sneak and right-click the controller with both hands empty to enable it again." |
| `advice.root_unpowered` | "Restore the origin chamber's power, then open and close the door by hand." |
| `advice.root_disabled` | "Enable the origin chamber again, then open and close the door by hand." |
| `advice.root_invalid` | "Repair the origin chamber's shell and doors, then open and close the door by hand." |
| `advice.door_fault` | "Complete one successful open and close of the door; cutting power still returns safely." |
| `advice.rearm` | "Close the door by hand from inside (if it is closed, open it first, then close it)." |
| `advice.entry_retry` | "Close the door by hand from inside (if it is closed, open it first, then close it), or cut and restore this projection chamber's power." |
| `advice.origin_retry` | "Cut this chamber's power, then reconnect it." |
| `step.enter` | "everyone enters the chamber" |
| `step.effect` | "%s player(s) still without the Quantum State effect" |
| `step.close` | "close the door from inside" |
| `note.root_check` | "Note: closing the door to depart will check the origin chamber first (up to about 10 seconds)." |
| `note.overworld_only` | "Note: only chambers in the vanilla Overworld can travel to parallel universes." |

zh_tw 的對應：
- `advice.admin` 用在 spec 附錄 A.3 原因 1、3、4 與 9（身分對不上）；
- `advice.mixed` 是讀碼勘誤第 2 點的新字句；
- 其餘一對一對應附錄 A.3。

### B.4 錯誤

| key | en_us |
|---|---|
| `error.target` | "Look at a quantum chamber's controller to check it." |
| `error.owner` | "Only a player can run this command, for themselves." |
| `error.unreadable` | "Could not read this chamber's data; please try again later." |

### B.5 成就（前綴 `advancements.quantumchamber.guide.`）

| key | en_us |
|---|---|
| `basics.title` | "Quantum Chamber Basics" |
| `basics.description` | "Get Adaptive Alloy. Next: build a hollow 7×7×7 alloy shell with 5×5 doors in the middle of the front; see the Quantum Chamber Manual." |
| `controller.title` | "Heart of the Chamber" |
| `controller.description` | "Place a Chamber Controller. Next: put a lever next to it and turn it on; comparator 3 means standby." |
| `quantum_state.title` | "Quantum State" |
| `quantum_state.description` | "Gain the Quantum State effect. Next: everyone with the effect enters; right-click the controller from inside to close the door." |
| `first_crossing.title` | "First Crossing" |
| `first_crossing.description` | "Reach a parallel universe. The projection chamber behind you can take you home; right-click a controller with a spyglass to check its status." |

### B.6 手冊（前綴 `book.quantumchamber.manual.`；每頁 13 行以內，D1 模擬核對）

| key | en_us |
|---|---|
| `title` | "Quantum Chamber Manual" |
| `page.1` | "Quantum Chamber: it takes you to a parallel universe with the same seed and fresh terrain. When you arrive, a projection chamber appears behind you: use it to go home or travel on." |
| `page.2` | "Building: a hollow 7×7×7 cube of Adaptive Alloy with 5×5 Quantum Bulkheads in the middle of the front. Stand outside facing the doors and place the controller centered above them. Needs 192 alloy, 25 bulkheads, 1 controller." |
| `page.3` | "Power: put a lever or redstone block next to the controller. Comparator: 0 off, disabled, broken or unregistered; 3 standby; 7 ready; 11 trip; 15 passage open. Sneak and right-click with empty hands to disable or enable." |
| `page.4` | "Departure: Potion of Quantum State = Awkward Potion + Echo Shard. Everyone drinks and enters; right-click the controller from inside to close the door. Pick a door in the corridor and you are sent back; walk out through the membrane once it opens." |
| `page.5` | "Going home: the projection arrives with your chamber's redstone circuit, so it is usually powered. Drink, close the door from inside, pick the cyan home door, and walk through. The origin must be powered, enabled and complete." |
| `page.6` | "Status: hold a spyglass and right-click a controller without sneaking, or look at it and type /quantumchamber status. Chat shows its state, whether it can depart, and why. Checking changes nothing." |
| `page.7` | "Advanced chamber: leave a one-block gap around a 7×7×7 chamber and wrap it in armor (553 alloy) to make 11×11×11. Departing from it creates an 11×11×11 projection. Its doors sit 2 blocks deep behind a front passage." |
| `page.8` | "Warning: you arrive at the same coordinates, maybe in the air, water or underground. A new projection replaces the blocks there and kills anyone inside. Only Overworld chambers reach parallel universes. /quantumchamber journal lists your travels." |

- zh_tw 的 `title` 是「量子艙手冊」；`page.1`～`page.8` 照 spec 附錄 A.6，每頁內文以「標題：」開頭，例如「量子艙：量子艙能帶你到平行宇宙…」。
- 複審重算：v0.2 的 en_us 各頁都在 13 行以內，第 8 頁加回 journal 那一句之後也是。D1 照樣重新模擬並記進報告。

## 審查處理（v0.1 → v0.2，一席：C1／I4／M20）

| 編號 | 審查意見（摘要） | 處理 |
|---|---|---|
| C-1 | V06／V07 放 M5 run，但 M5 run 的規則沒寫：gates.ps1 類別白名單、begin／complete 與增量、原生 checkpoint、Ubuntu | 讀碼勘誤第 1 點寫明全部規則與 fallback；新類別加進 `$M5RunClasses` 與 `S/README.md`（M10 前例）；R1b 的 Step0 逐項核 fixture；自我檢查改寫 |
| I-1 | 「全部票數不變」會被原版的 UNKNOWN 暫時票弄成假紅 | 讀碼勘誤第 17 點：排除 UNKNOWN、加 chunk 載入狀態；V06 明寫數 root_check 票 |
| I-2 | NC7 打不到副手判斷；V09 副手案例沒寫用哪隻手 | V09 副手案例拆成主手與副手兩步；NC7 拿掉（負控只守核心分支） |
| I-3 | 「登記並供電照 M1」在非就緒狀態登記不了 | 改成放紅石塊加 `refreshState`，讓協調器自己登記 |
| I-4 | R1 讀取的來源對照有缺口 | (a) 宇宙代號在呼叫端接住，顯示「平行宇宙」；(b) 原艙行的判斷順序寫明；(c) 身分規則照協調器（讀碼勘誤第 15 點），沒有大小的兩句字句（第 14 點）；(d) 不呼叫資格預覽（第 16 點）；(e) 乙表來源對照表 |
| M-1 | 路徑記號與行號 | 改成 `G/`；boundary 比對行號改成 `:44-48` |
| M-2 | 自我檢查說 R1 比 spec 多一個方法 | 改寫：spec 本來就是 5 個 |
| M-3 | R1、R2 的類別沒寫要註冊 | 開頭與每片都寫明 |
| M-4 | V04 的 `isUsingItem` 永遠成立；「沒有開始旅程」太弱 | 改成斷言 `interactBlock` 回傳 `isAccepted()`；拿掉同一 tick 的旅程檢查 |
| M-5 | V12 的操作者與收尾 | 改由艙外的 `operator`；加 `NativeCheckpointCases.begin` 與 `trustedTeardown`；另加走廊入口案 |
| M-6 | V05「報告和 V04 相同」沒有直接驗 | R2 加 `spyglass_matches_command` |
| M-7 | V06／V07 的 B 狀態 | 建好之後立刻打開 B 的門；V07 明寫 B 的門開著 |
| M-8 | spec 要求 Step0 核的兩點沒收 | 讀碼勘誤第 18 點記為已結案 |
| M-9 | 成就只驗第 3 步不公告 | D1 改成 4 個都靜態斷言 toast、announce、parent、背景 |
| M-10 | en_us 字句與分隔符 | `place.home_world` 改 "the home world"；`step.effect` 補主詞；手冊第 2、4 頁補意思；分隔符用 JSON 字串，寫明 zh_tw 的值 |
| M-11 | 手冊第 8 頁剛好 14 行 | 每頁上限改 13 行；第 8 頁刪一句；D1 重新模擬 |
| M-12 | 節流放的位置和 spec 不同 | 節流移到 status（`StatusClickThrottle`），port 的實作先節流再報告 |
| M-13 | `projectionTier` 的寫法；兩筆紀錄時的大小；`findParticipants` 是實例方法 | R1b 寫明用 `INSTANCES.get`；兩筆時用沒有大小的字句；R1a 寫明 `new ChamberOccupantService()` |
| M-14 | 負控數量超出 AGENTS 指引 | 減到 4 項（NC1、NC2、NC5、NC8），只跑相關 batch |
| M-15 | R2 驗證的理由不準 | 讀碼勘誤第 19 點改寫 |
| M-16 | JAR 檢查的寫法 | 寫明 `-Artifacts`；D1 另列 JAR 內容 |
| M-17 | 身分不符與丁沒有執行期驗證 | R1a 加 `status_reports_identity_mismatch`；丁只靠審查與理由 |
| M-18 | F1 漏了兩件事 | F1 第 2 點寫明要先問使用者；第 3 點記錄設計文件不改 |
| M-19 | R1 太大 | 拆成 R1a（原艙、指令）與 R1b（投影艙、M5 run） |
| M-20 | `UNRECOGNIZED` 行數；乙 5 混合時用哪句 | C1 寫明「標題加三行」；有 MIXED 時用 `advice.mixed` |

## 審查處理（v0.2 → v0.3，同一席窄範圍複審：C0／I1／M4）

C-1、I-1～I-4 的主體都處理到位。

| 編號 | 審查意見（摘要） | 處理 |
|---|---|---|
| N-1 | 「`_windows` 的 test 在 Ubuntu 會略過」是錯的：`NativeCheckpointCases.begin` 在兩個平台都真跑 | 讀碼勘誤第 1 點改寫；R1b Step0 加兩項：HomeEntry 在 Linux 能不能跑、Ubuntu M5 步驟 15 分鐘時限的餘裕（不夠就換候選，不放寬時限） |
| M-1 | 兩句新字句應在 plan 確認時問使用者 | 讀碼勘誤第 14 點改成 plan 確認時先問 |
| M-2 | 「混用加其他缺項也用這句」是 controller 的決定 | 改成第 2b 點，標明是 controller 的決定，plan 確認時一併告訴使用者 |
| M-3 | 手冊 en_us 第 8 頁拿掉 journal 句和意思一致的要求相衝 | 加回；複審重算各頁都在 13 行以內 |
| M-4 | V07 要確保 A 的 `homeChunks` 都已載入 | V07 加這一項前置確認 |
