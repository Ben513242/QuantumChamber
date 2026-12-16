# Linux dedicated server 支援：實作計畫

- 依據：spec v1.0 `docs/superpowers/specs/2026-12-16-linux-server-design.md`（下稱 spec）。範圍、裁示與決定都以 spec 為準，本計畫只寫做法與驗證。
- 狀態：v1.0（2026-12-16）。草稿經一席審查（C0／I2／M16）：I-1（草稿把測試機的連線資訊寫進要 commit 的檔）與 I-2（L4 的下載來源、授權與操作細節）已修；Minor 全部處理，見各節。
- 工作樹 `C:/Users/Ben/Documents/minecraft QuantumChamber/.worktrees/linux-server`，分支 `codex/linux-server`。git 指令加 `-c safe.directory="<工作樹>" -c safe.directory="C:/Users/Ben/Documents/minecraft QuantumChamber" -C "<工作樹>"`。
- 路徑記號：`P/`＝`src/main/java/dev/quantumchamber/`，`J/`＝`src/test/java/dev/quantumchamber/`，`G/`＝`src/testmod/java/dev/quantumchamber/gametest/`，`M/`＝`G/mixin/`，`S/`＝`scripts/verification/`。
- 共通規則（AGENTS）：
  - 逐檔 stage；每次 push 與每次手動 dispatch CI 之前都先 `Get-Date`，避開 06:45～08:00；
  - 正式類別名稱不可含 Probe；不改 T4 檔；不放寬時限、不加 CI 段；測試期間不讀 `run/`；不假造結果；
  - 每片結案紀錄 10 行以內，寫在 note。
- Spark（Linux aarch64 測試機）：連線方式、帳號與執行程序只記在 controller 的本機記憶，**不寫進 repo**。原則：只測已 push 的 SHA；每個 SHA 用全新的 checkout（和 CI 一樣是全新的 GameTest 世界）；先確認可用記憶體足夠；Gradle 的三個 task 各自一次呼叫，前一步失敗也照跑下一步（spec 6.1）。

## Step 0（L1 開工時）

1. 對 spec 第 2 節與 5.2 的行號逐條重核（`git grep -n`），不符就照實更正在 note。
2. 對 `Platform.isWindows` 做全 repo grep，產出 spec 5.4 的完整清單（字尾與非字尾分開），寫進 note。
3. 核 spec 1.2「不改存檔格式」：L1～L3 要改的檔案清單裡，沒有 `persistence/` 的編解碼、NBT 欄位或 schema 版本。
4. 檔案系統類型的實測（spec 3.4）：`PosixPlayerCheckpointVerifierTest` 印出 `Files.getFileStore(@TempDir).type()`（比照 `J/` 既有測試印診斷行的做法），Ubuntu CI 從 artifact `quantumchamber-tests-ubuntu` 的 JUnit XML 讀，Spark 從本機 XML 讀，兩者都記在 note。

## L1：判斷點、POSIX verifier、改寫必紅斷言（高風險，兩席審查）

### 改動

- `P/persistence/CheckpointPlatform.java`（新，public enum：`WINDOWS`、`POSIX`、`UNSUPPORTED`）。
- `P/persistence/PlayerCheckpointStore.java`：
  - 新增 `private static CheckpointPlatform platform()`，委派給 package-private 的純函式 `classify(boolean windows, boolean linux, boolean mac)`；`platform()` 是唯一呼叫 `Platform.isWindows()`／`isLinux()`／`isMac()` 的地方；
  - `unsupportedReason(Path)`、`verifyAndForce` 依 spec 3.1 的表分派，每個方法只呼叫一次 `platform()`。WINDOWS 分支的程式碼原封搬進去，逐字不變；
  - `NON_WINDOWS` 改成 spec 3.1 的 UNSUPPORTED 原因（含 `os.name`）；
  - 新增 `public static boolean nativeCheckpointPlatform()`；
  - 類別說明（`:19-23`）改寫。
- `P/persistence/PosixPlayerCheckpointVerifier.java`（新）：照 spec 3.3。
  - `verifyDirectory(Path)`：目錄鏈第 1～7 步；第 6 步的「目錄 fsync 可用」記在 static 的 `ConcurrentHashMap.newKeySet()`，鍵是 `saveReal` 加 `target` 的 `fileKey`。
  - `verify(Path, NbtCompound)`：玩家檔第 1～9 步。
  - 同裝置、檔案系統拒絕清單各自寫成 package-private 的 static 純函式（例如 `sameDevice(Object, Object)`、`rejectedFileSystem(String)`），給 JUnit 用。
  - 失敗訊息都帶步驟名稱。同裝置的檢查排在檔案系統類型之前。
- `P/superposition/SuperpositionSessionManager.java:1428-1431`：只改說明文字。
- `M/CheckpointPlatformFaultMixin.java`：
  - 改成 `@Inject(method="platform", at=@At("HEAD"), cancellable=true, remap=false, require=1)`，handler 是 `private static void …(CallbackInfoReturnable<CheckpointPlatform> cir)`：`CheckpointPlatformFault.platformUnsupported()` 只呼叫一次，為真時 `cir.setReturnValue(CheckpointPlatform.UNSUPPORTED)`；
  - 拿掉不再用的 JNA import；
  - 同型前例：`M/M4LegacyGameTestFilterMixin.java:33-34`。
  - `G/CheckpointPlatformFault.java` 的說明改寫，並註明：平台模擬開著時呼叫 `nativeCheckpointPlatform()` 也會讓 `consulted` 加一，所以模擬期間的測試不要呼叫它。
- 測試（spec 5.1、5.2）：
  - `J/persistence/PosixPlayerCheckpointVerifierTest.java`（新，`@EnabledOnOs({LINUX, MAC})`；同裝置案另加 `@EnabledOnOs(LINUX)`）；
  - `J/persistence/CheckpointPlatformRulesTest.java`（新，所有平台）：`classify` 的三種結果、拒絕清單、`sameDevice`；
  - `J/persistence/NonWindowsPlayerCheckpointStoreTest.java` 改名 `PosixPlayerCheckpointStoreTest.java`（`git mv`）：註記從 `@DisabledOnOs(OS.WINDOWS)` 改成 `@EnabledOnOs({LINUX, MAC})`，內容改成 Linux／macOS 上預檢與 checkpoint 都通過；
  - `G/` 下抽出共用的去重記號 helper（從 `M7RearmGameTests:358` 的 private `CheckpointMemo` 搬出，例如 `G/CheckpointWarningMemo.java`），`M7RearmGameTests` 改用它（T4 檔都沒有引用它，審查已 grep 確認）；
  - `G/M2CorridorGameTests.java`：`:1914`、`:1916` 與 `:4406-4420` 照 spec 5.2；
  - `G/M7HomeSpikeGameTests.java`：Ubuntu 案改名（例如 `checkpoint_capability_is_confirmed_on_ubuntu`），batch 名稱 `m7_home_ubuntu` 不變；`formalPlatform` 拿掉 `windows` 參數與 `!windows` 分支（裡面有舊的 NON_WINDOWS 字串），兩個平台都等正式入場；新案保留 `!Platform.isWindows()` 的平台斷言；`S/m7-inventory.json:450` 同步改名；
  - `G/M7RearmGameTests.java:141`、`:149`、`G/M9PrepareTimeoutSupport.java:179`：改用 `PlayerCheckpointStore.nativeCheckpointPlatform()`；
  - spec 5.2 列的註解與說明一併改寫（`M7RearmGameTests:356` 引用了舊案名）。

### 驗證（Tier 1，加上受影響的段）

Windows 本機（工作樹根目錄，pwsh，先設 `GRADLE_OPTS` 與 UTF-8 console）：
1. `.\gradlew.bat test`：全過（Posix 兩個類別在 Windows 是 skipped，Rules 測試要執行）。
2. `.\gradlew.bat build` 之後，比照 `build.yml:761` 跑 `& ./scripts/verification/m6-ci-gametest.ps1 -VerifyOnly -Artifacts @(Get-ChildItem build/libs -Filter '*.jar' | ForEach-Object FullName)`。這和 windows-native 重複，但這片新增正式類別，先在本機擋住 JAR 檢查的紅燈（M10 P3 曾因類別名稱含 Probe 在 CI 失敗）。
3. default GameTest：`gates.ps1 -Mode GameTest -Label l1-default`，0 失敗。
4. M5 GameTest：`gates.ps1 -Mode M5GameTest -Label l1-m5`，0 失敗。
5. M7 段：`m7-ci-gametest.ps1 -Platform Windows -Segment <段>`（`-ExpectedHead` 預設是 HEAD，`-OutputRoot` 預設是新的 `.superpowers/m7-<guid>`），跑 Main、Corridor、Entry、ExploreEntry 四段，都通過。

定向負控（AGENTS 高風險 Task，只對吞物核心做少量）：在 Spark 的拋棄式複本上，分別暫時拿掉「完整 NBT 比對」與「開檔前的一般檔案檢查」，確認 `PosixPlayerCheckpointVerifierTest` 的 NBT 不相等案與 FIFO 案各自變紅；複本用完即刪，不 commit。

Spark（push 之後，同一個 SHA）：`build`、`runGameTest`、`runGameTestM5` 全綠；JUnit XML 裡 Posix 兩個類別是執行而不是 skipped；M5 的 `m5_universe_m9_old_timeout_vs_close_timeout_first` 通過。

CI（push）：
- `windows-native` 綠；
- Ubuntu `build` 讀 artifact `quantumchamber-tests-ubuntu`：兩個 Posix 類別是執行、default／M5／M6 與 legacy 0 失敗；記錄各 GameTest 步驟的耗時（spec 6.3：default、M5、「M6 與 legacy」上限都是 15 分，超過就停下來問使用者，不自行放寬）；
- Ubuntu 紅了就依 spec 6.1 修（D-7）。L1 之後第一次在 Linux 走過預檢與 checkpoint 的可攜案例可能不只 spec 5.2 的表（審查推論：default 約 13 案、M5 數十案），紅燈範圍以實跑為準。

### 審查

兩席平行：規格席（對 spec 3.1～3.4、5.1、5.2 逐條）、技術席（POSIX 語意、Windows 路徑逐字不變、平台模擬的所有使用者、執行緒卡住的風險）。Important 修完後同席窄審；Minor 同輪修。

## L2：在 Linux 真跑的核心案例（一席審查）

開工條件：L1 的 Ubuntu `build` 與 Spark 都綠、L1 兩席審查的 Important 都修完。理由：L2 的 push 是 spec 6.2 計數的第 1 次，必須第一次就綠。

- `G/M2CorridorGameTests.java`：
  - `native_drink_retains_effect_and_milk_returns_whole_cohort_windows`：開頭的平台判斷改成 spec 5.3 的規則，並先斷言 `unsupportedReason(server)` 為空；
  - `cohortWalk`（`:854-855`）加參數，只有 `native_cohort_walks_seam_splits_merges_and_returns_windows` 走新規則，south／east／west 三案照舊略過。
- `G/M5UniversePassageGameTests.java`：`passage_expires_after_one_of_two_crossed_and_the_chamber_opens_a_new_session_windows` 同上。
- 共用的規則寫成 testmod 的小 helper（例如 `G/NativeCheckpointCases.java`），三案共用。
- 驗證：Windows `.\gradlew.bat test`、default 與 M5 GameTest；Spark 三步；CI 的 Ubuntu XML 裡三案通過，記錄步驟耗時。

## L3：字句、README、spec 修訂、改成必要檢查（一席審查）

1. 字句：`src/main/resources/assets/quantumchamber/lang/zh_tw.json`、`en_us.json` 照 spec 4.1；`J/chamber/M9LangTest.java:62` 同步。
2. README：照 spec 4.2、4.3 改寫 M1.2 節那段、M7 節第 102 行、第 247 行的字句表；更正 hardlink 的說法（spec 3.5）。README 開頭的狀態列不在這片改，結案整合時再寫。
3. spec 修訂：M2 spec、M2 lateral spec、M9 spec 文末各加一節修訂，指向本 spec（spec 3.8）。
4. 驗證：Windows `.\gradlew.bat test`；CI。
5. 改成必要檢查（spec 6.2）：
   - 計數：L2 的 push 是第 1 次、L3 第 1 步的 push 是第 2 次；第 3 次只等自然出現的程式 push（例如審查修正或 L4 的修正），不做人為的 commit，所以這一步可能延到 L4 之後。重型 dispatch 與 Spark 都必須在第 3 個 SHA 上做。
   - 第一次 dispatch 重型 CI 是 L1 之後 Ubuntu Main 段第一次跑（含 T4 檔 `M7HomeClosureGameTests`）。它在 Linux 紅的話，停下來問使用者（spec 1.2）。
   - 三項成立之後，先向使用者報告證據（三個 SHA、各自的 Ubuntu run、重型 CI run、Spark 結果），再改 `build.yml`、AGENTS、測試分層 spec 文末修訂。改 `build.yml` 時 grep「不採計」「不擋」，把跟著過時的註解（第 29、652、674 行等）與步驟名稱一併改。改完 push，讀回 V4。

## L4：Spark dedicated server smoke（開始前先問使用者）

開始前要問使用者的一題，合併下列授權：人工代操作的開始；Fabric API 從 `maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.102.0+1.21/` 下載；第一次開服時 launcher 從 Mojang 下載原版 server.jar；EULA 由使用者同意或明確授權 controller 寫 `eula=true`（比照 M7 smoke 文件第 40 行「下載要使用者授權」的前例）。

準備：
- release JAR：Windows 工作樹 `.\gradlew.bat build` 產出，先對它跑 `m6-ci-gametest.ps1 -VerifyOnly -Artifacts`（不含 testmod），再傳到 Spark 的 smoke 資料夾 `mods/`，兩邊記 SHA-256。
- Fabric server launcher：沿用本機已有的 `C:\Users\Ben\Documents\QC-acceptance-evidence\downloads\2026-12-04-fabric-launcher\fabric-server-mc.1.21-loader.0.17.2-launcher.1.1.2.jar`（M7、M9 smoke 用過，SHA-256 `5B993982…D9D8B`，見 M7 smoke 文件第 259 行），傳到 Spark 後核對雜湊。官方來源是 `meta.fabricmc.net/v2/versions/loader/1.21/0.17.2/<installer>/server/jar`，不在 maven。
- `server.properties`：`online-mode=false`、`white-list=true`、`enforce-whitelist=true`、`server-ip=<測試機的區網位址>`、`level-name` 用新的測試世界名稱。
- `whitelist.json` 只放 QC_A、QC_B，`ops.json` 放 QC_A（唯讀查詢指令要 op）。離線 UUID 的算法是 `UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(UTF_8))`；放好後在伺服器 log 核對登入的 UUID 相同。
- 用 JDK 21 啟動（測試機的系統 Java 是 1.8），`-Xmx4G nogui`，背景執行，log 留在同一個資料夾。
- 停服：對伺服器的確切 PID 送 SIGTERM（原版的 shutdown hook 會存檔），在 log 核對有存檔與正常結束；不用 `kill -9`。
- 連線：先從 Windows `Test-NetConnection <測試機> -Port 25565`；測試機沒有 sudo，連不到就請使用者處理防火牆。

執行（spec V5）：Windows 工作樹 `.\gradlew.bat runClient --args='--username QC_A'`（必要時再開 QC_B）連到測試機，用 `C:\Users\Ben\Documents\QC-acceptance-evidence\tools` 的代操作工具：
1. 入艙 → 走廊 → 喝牛奶整組返還 → 重啟伺服器 → 讀回位置與物品；
2. 塌縮到宇宙 → 從投影艙走 HOME 回到原艙 → 讀回位置與物品；
3. 伺服器 log 的 `quantumchamber` WARN／ERROR 沒有出現「checkpoint」。

結果寫進 note 與 README（spec 4.2 的 aarch64 字句改成含伺服器實測）。

## 結案

- note 結案節 10 行以內：各片改動、Tier、CI run、Spark 結果。依 [Q6] 寫明 x86_64（CI）與 aarch64（Spark）各驗了什麼、沒驗什麼（spec 6.1）；依 V6 寫明 macOS 沒有實際執行。
- 合併 main 之前手動 dispatch 重型 CI（先 `Get-Date`），Windows 各 job 綠；Ubuntu 依 6.2 是否已改成必要檢查決定。
- README 狀態列、合併 main、打 tag、刪除工作樹另問使用者。
