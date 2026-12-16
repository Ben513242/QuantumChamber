# Linux dedicated server 支援

## 最新：整合紀錄（2026-12-16 20:3x）

- 依下一節「整合裁示」的第 1 題執行：
  - 19:20 先把整合裁示的原文與 README 的連結例子（第 4 題）commit 成 `9031835` 並 push。
  - 在分支 head `9031835` 手動 dispatch 重型 CI，run 49784591080 的 13 個 job 全 success：Ubuntu `build`、`m7-validation` 的 Ubuntu 與 Windows、`windows-native`、`m6-native`、`cross-restart-native`、`m7-home-native` 六組與 aggregate。
- main：20:31 在主 checkout 以 `git merge --ff-only` 從 `8002b6e` 前進到 `9031835`（12 筆），push 之後 `ls-remote` 讀回 `9031835`，主 checkout 的 porcelain 是空的。
- tag：annotated `linux-server`，object `5de0d242cebfe27ab273a0ae403a9e919a977bdd`，peeled `9031835`。push 並讀回，之後不移動。
- README 開頭的狀態列照第 3 題加一則，寫在這一筆整合狀態文件。
- 這一筆 push 之後：
  - 等它的 `windows-native` 綠，main 再以 `--ff-only` 跟上；
  - 再退役工作樹 `.worktrees/linux-server`（比照 M10，以文字紀錄取代備份，分支保留）。
  
  退役的結果由下一個任務開工時記錄。
- 留著沒刪：
  - repo 外的 smoke 證據 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-16-linux\`；
  - 測試機上的 smoke 資料夾與執行紀錄。
  
  要刪的話另問。
- 6.2 還沒成立：計數 2/3，見下一節 controller 讀法。之後第一個程式 push 的 Ubuntu `build` 第一次就綠，就在那個 SHA dispatch 重型 CI、跑 Spark；三項成立就改 `build.yml`、AGENTS 與測試分層 spec（spec 6.2）。

## 整合裁示（2026-12-16 19:1x）

使用者先打字「可以下一步」。controller 以 AskUserQuestion 問 4 題，題目與選項都由 controller 撰寫，4 題都選建議項：

1. 題目：「Linux 支援 L1～L4 都完成了，重型 CI 在 ea52afa 全綠；之後只多改了一個 M5 測試案例。要怎麼整合進 main？」
   - 選：「重跑重型 CI，綠了就合併、打 tag（建議）」——「在分支最新版本手動跑一次重型 CI，全綠之後 main 以 --ff-only 前進，打 annotated tag `linux-server`；工作樹比照 M10 以文字紀錄取代備份後刪除，分支保留。」
   - 未選：「重跑重型 CI，綠了只合併」、「先不合併」。
2. 題目：「Ubuntu 改成擋合併的必要檢查，條件是你定的「連續 3 次程式 push 第一次就綠，加上第 3 個版本的重型 CI 與 Spark 都綠」。中間一次偶發紅燈已修好，但計數因此歸零；目前連續綠 2 次，重型 CI 與 Spark 是在第 1 次的版本上綠。接下來沒有待 push 的程式改動，要怎麼處理？」
   - 選：「等之後自然出現的程式 push（建議）」——「照原規則，build.yml 先不改。之後任何程式改動 push 第一次就綠，再在那個版本跑重型 CI 與 Spark，三項成立就改。合併 main 不用等它。」
   - 未選：「現在就改」、「合併後連同 main 一起算」。
3. 題目：「README 開頭的狀態列，要不要加一則 Linux 支援的說明？字句在合併 main 時才寫，只寫已實際驗過的內容。」
   - 選：「加一則（建議）」——「例如：「Linux dedicated server 支援已整合（日期）：存檔放在 Linux 本機檔案系統就能出發，x86_64 與 aarch64 都實際驗過；macOS 沿用同一套檢查，但沒有實際執行。細節見 M1.2 節的「支援平台」。」」
   - 未選：「不加」。
4. 題目：「README「支援平台」段有一句「玩家檔本身的問題（超過 64 MiB、損壞）要到入場後的 checkpoint 才會發現」。舊版那段還舉了「玩家檔是連結」的例子，兩個平台也確實要到 checkpoint 才擋下連結。要補回去嗎？」
   - 選：「補成「是連結、超過 64 MiB、損壞」（建議）」——「例子更完整；只改括號裡的舉例，規則不變。」
   - 未選：「維持你之前核准的字句」。

controller 讀法：
- 第 2 題選的是「等之後自然出現的程式 push」，沒有選「合併後連同 main 一起算」。所以合併 main 時那次 push 的 CI 只當參考、不計入。
- 計數仍是 2/3（`ea52afa`、`319694a`）；之後出現的程式 push 第一次就綠就算第 3 次，再在那個 SHA 跑重型 CI 與 Spark。
- 這些授權都只用這一次，比照 M7～M10，不外推。

## 目前狀態與待決事項（2026-12-16 19:00，無人職守期間；待決事項已由上一節裁示）

- L1～L4 都做完了，各片結案在文末。分支 head 是 `319694a` 之後的文件 commit。沒有合併 main、沒有打 tag，工作樹保留。
- 驗了什麼（[Q6]）：
  - x86_64（GitHub Ubuntu CI）：JUnit（含 POSIX 類別）、default、M5、M6 與 legacy GameTest；重型 CI 的 `m7-validation` Ubuntu 綠。
  - aarch64（Spark）：`build`、default、M5，以及 release JAR 開 dedicated server 的人工 smoke（V5 兩點 PASS）。Spark 沒跑 M6、legacy、M7 各段。
  - macOS：只有編譯；POSIX 的 JUnit 只在 Linux 跑過，沒有任何實際執行（V6）。
- 重型 CI：`ea52afa` 手動 dispatch，run 49767377989 的 13 個 job 全 success。
  - 其中 `m7-validation` Ubuntu 7 分 28 秒，是 Linux 入場打開之後第一次跑，含 T4 的 `M7HomeClosureGameTests`。
  - `319694a` 只改 testmod 的一個 M5 案例；合併前要不要在最終 SHA 再 dispatch 一次，由合併時決定。
- 6.2「Ubuntu 改成必要檢查」還沒成立，`build.yml` 沒改：
  - `aab5f79` 的 Ubuntu 偶發紅（已修），計數歸零；
  - 之後 `ea52afa`（第 1 次）、`319694a`（第 2 次）的 Ubuntu `build` 都是第一次就綠；
  - 第 3 次要等自然出現的程式 push，依 6.2 不做人為 commit。第 3 個 SHA 還要再 dispatch 重型 CI 並跑 Spark。
- 要問使用者：
  1. 合併 main、打 tag、刪除工作樹；
  2. README 開頭的狀態列；
  3. README 支援平台段要不要補回「玩家檔是連結」的例子（L3 結案的 M-2）；
  4. 6.2 第 3 次 push 怎麼湊（等自然 push，或另做決定）。

## Step0（2026-12-16）

### 開工

- 使用者在 M10 整合完成之後說：「開始 Linux 支援，先問那 6 題，然後對話可以由 QuantumChamber Linux 專用伺服器 這個對話接續」。6 題由前一個對話以 AskUserQuestion 分兩次問，約 14:1x 答完（記憶檔 `linux-server-support-task.md` 在 14:15 寫入）。
- 14:1x 從 main `8002b6e` 開工作樹 `.worktrees/linux-server`、分支 `codex/linux-server`。`EnterWorktree` 會因主 checkout 的 dubious ownership 拒絕，所以用絕對路徑工作。
- 這個任務源自使用者 2026-12-15 貼的任務單「讓 QuantumChamber 支援 Linux dedicated server（公開發行阻擋項）」。當天只做唯讀分析，要點在下方「12-15 分析的重核」。

### 範圍裁示原文（6 題）

題目與選項都由 controller 撰寫。未選選項只留下標籤，說明的原文沒有保存。

1. 驗證政策——題目：「Linux 支援要不要推翻 11-24 的「只以 Windows 驗證」？目前 Ubuntu CI 照跑但不擋合併、也不修；M5 有一案因為 Linux 一律拒絕入場，每次都紅。」
   - 選：「分階段改成擋合併（建議）」——「實作期間 Ubuntu 仍不擋；等 Linux 入場打開、Ubuntu CI（含 m7-validation 的 Ubuntu）連續綠之後，才把 Ubuntu 改成擋合併的必要檢查。從那之後 Linux 的失敗也要修。」
   - 未選：「立即改成擋合併」、「維持只以 Windows 驗證」。
2. 符號連結——題目：「Linux 伺服器上，存檔路徑如果含有符號連結（例如 world 資料夾或它的上層是連結，Docker 或主機商常這樣掛載），玩家存檔檢查點要怎麼處理？」
   - 選：「存檔根以上允許、以內拒絕（建議）」——「world 資料夾本身與它的上層是連結可以接受；world 資料夾裡面（playerdata 等）出現連結就拒絕入場，避免檢查點寫到存檔以外的地方。」
   - 未選：「一律拒絕」、「一律允許」。
3. macOS——題目：「macOS 也是同一類的系統（POSIX）。這次要不要一併開放 macOS 的入場（單人或伺服器）？」
   - 選：「一起開放」（不是建議項）——「沿用同一套檢查，但只有程式碼與 JUnit 驗證，沒有實機、也沒有 CI。」
   - 未選：「不開放，只做 Linux（建議）」。
4. 訊息措辭——題目：「出發被拒時的訊息目前是「存檔所在的磁碟不支援量子旅行（需要 Windows 本機 NTFS），不能出發。」，Linux 支援之後這句會誤導。訊息與 README 要怎麼改？」
   - 選：「改成不綁平台的說法（建議）」——「訊息改成不提 Windows 的通用句（例如「存檔所在的磁碟或系統不支援量子旅行，不能出發。」，英文同步）；README 寫明支援 Windows 本機 NTFS 與 Linux 本機檔案系統，網路磁碟與 macOS 不支援。確切字句寫進 spec 給你看過再定。」
   - 未選：「依平台顯示不同訊息」、「訊息先不改」。
5. smoke 帳號——題目：「在 Linux 測試機（區網的 DGX Spark）上做 dedicated server 人工 smoke 時，客戶端用什麼帳號連線？」
   - 選：「離線模式＋白名單（建議）」——「伺服器設 online-mode=false，只開在區網，白名單只允許測試用的 QC_A、QC_B。不用你的正版帳號，和 M7～M9 的 smoke 一樣。」
   - 未選：「正版帳號」。
6. arm64 CI——題目：「要不要在 GitHub Actions 加 arm64（Linux aarch64）的 runner？測試機 Spark 是 aarch64，GitHub 的 ubuntu-latest 是 x86_64。」
   - 選：「不加，由 Spark 驗 aarch64（建議）」——「CI 只跑 x86_64 的 ubuntu-latest；aarch64 由 Spark 的本機測試與 smoke 驗證，結案時寫明兩邊各驗了什麼。不新增 CI 段。」
   - 未選：「加一個 arm64 job」。

controller 讀法（不是使用者裁示）：
- 第 4 題的選項說明寫了「macOS 不支援」，和第 3 題「一起開放」衝突，是撰題疏漏。以第 3 題為準：README 寫 macOS 開放但沒有實機與 CI 驗證，確切字句在 spec 給使用者確認。
- 第 1 題的「連續綠」沒有給次數，由 spec 提案、給使用者確認。改成必要檢查之前，先向使用者報告證據。
- 第 3 題開放 macOS，不代表要加 macOS CI；加 CI 段仍屬紅線。

### M10 收尾紀錄（工作樹退役，前一個對話在 14:0x 執行）

- 9×9×9 評估工作樹：用 `git worktree remove` 刪除。
- M10 工作樹：`git worktree remove --force` 報 Filename too long，但登記已經解除。改用 `Remove-Item` 刪除寫死的路徑（40,511 檔，7 秒），再 `git worktree prune`。
- 兩條分支在本機與 origin 都保留；W10 producer 工作樹沒動。
- 14:1x 讀回：
  - `.worktrees/` 底下只剩 `linux-server` 與 `m6-w10-m5-producer`；`git worktree list --porcelain` 沒有 prunable；
  - `codex/m10-advanced-chamber` 在本機與 origin 都是 `8002b6e`，`codex/9x9x9-eval` 都是 `664fd60`。

### main 與 tag `m10` 的重型 CI 讀回

14:16 三個 run 都還在跑，15:2x 讀回（時間為 UTC）：

| run | 觸發 | Windows 各 job | Ubuntu |
|---|---|---|---|
| 49726529109 | main push `84818a1` | 全 success：`windows-native`、`m7-validation`（05:27→06:25）、`m6-native`、`cross-restart-native`、`m7-home-native` 六片與 aggregate | `m7-validation` success；`build` failure |
| 49726547366 | tag `m10` push（`84818a1`） | 全 success（`m7-validation` 05:27→06:43） | `m7-validation` success；`build` failure |
| 49732124627 | main push `8002b6e` | 全 success（`m7-validation` 06:07→07:20） | `m7-validation` success；`build` failure |

三個 run 的整體 conclusion 都是 success。Ubuntu `build` 依 2026-11-24 的規定不採計；讀 log 確認 `49726529109` 與 `49732124627` 都是 `runGameTestM5` 的 `unfinished=[m5_universe_m9_old_timeout_vs_close_timeout_first]`，就是本任務要處理的那一案。

### 12-15 分析的重核（main `8002b6e`）

- 從 12-15 分析時的 `4a4cbfc` 到 `8002b6e`，下列檔案都沒有改動：`PlayerCheckpointStore`、`WindowsPlayerCheckpointVerifier`、`WindowsCheckpointNative`、`HomeReceiptStore`、`SuperpositionSessionManager`、`NonWindowsPlayerCheckpointStoreTest`、`CheckpointPlatformFault`(`Mixin`)、`M4LegacyGameTestFilterMixin`、`M7HomeSpikeGameTests`、`M9PrepareTimeoutSupport`、`M2CorridorGameTests`、兩個 lang 檔。有改動的是 `build.yml`（測試分層整理）、README（M10）、`M5UniversePassageGameTests`（預載）。
- 改成支援 Linux 之後一定會紅的既有斷言，從 12-15 的 4 處更正為 5 處：
  1. JUnit `NonWindowsPlayerCheckpointStoreTest`（斷言「非 Windows」拒絕）；
  2. default GameTest `unsupported_checkpoint_platform_rejects_start_without_residue`（`M2CorridorGameTests:1914`、`:1916`）；
  3. `assertCheckpointPlatformContract`（`M2CorridorGameTests:4406-4420`）；
  4. M7 `checkpoint_capability_remains_rejected_on_ubuntu`（`M7HomeSpikeGameTests:17`，`m7-inventory.json` 的 `ubuntu` 清單）；
  5. **新找到**：M7 `participant_close_latch_shows_idle_until_player_reclose`（`M7RearmGameTests:141`、`:149`，可攜 batch `m7_home_rearm_idle`，兩平台都跑）。
- 改訊息字句時另要同步的斷言：`M9LangTest:62`（逐字比對）。字句的定義在 M9 spec 第 1010 行。
- `_windows` 結尾的方法 131 個（12-15 是 126），`_windows` 結尾的 batch 219 個（12-15 是 214），差額是 M10 新增的案例。
- 84818a1 的兩個重型 run 裡，`m7-validation` 的 Ubuntu 都是 success；Ubuntu `build` 都是 failure（M5 那一案）。
- Spark（aarch64）在 12-15 對 main `4a4cbfc` 的基準：`build` 成功（JUnit 1480、失敗 0、略過 28）、default GameTest 199/199、M5 104 案只有 `m5_universe_m9_old_timeout_vs_close_timeout_first` 失敗，前一行是「checkpoint 尚未驗證非 Windows」的拒絕 WARN，和 Ubuntu CI 同因。

### spec 裁示（2026-12-16 14:4x）

spec v0.1 經兩席審查（規格席 C0／I6／M9、技術席 C0／I4／M13），controller 抽查屬實後改成 v0.2，再以 AskUserQuestion 分兩次問第 11 節的 7 題。題目與選項由 controller 撰寫；7 題都選建議項。

1. 題目：「Linux 支援 spec 第 4.1 節：出發被拒的「平台」訊息要改成哪一句？（現在是「存檔所在的磁碟不支援量子旅行（需要 Windows 本機 NTFS），不能出發。」，Linux 支援之後會誤導；key 不改，英文同步）」
   - 選：「照提案（建議）」——「中文「存檔所在的磁碟或系統不支援量子旅行，不能出發。」；英文「This save's drive or system does not support quantum travel.」」
   - 未選：「加上看 log 的提示」——「中文「存檔所在的磁碟或系統不支援量子旅行，不能出發（原因見伺服器紀錄）。」；英文「This save's drive or system does not support quantum travel (see the server log for the reason).」」
2. 題目：「Linux 支援 spec 第 4.2、4.3 節：README 的支援平台段與已知限制要照右邊的提案寫嗎？（macOS 照你第 3 題寫成開放；第 4 題說明裡的「macOS 不支援」是我撰題的疏漏）」
   - 選：「照提案（建議）」——「列出支援與會被拒的情況、驗證範圍（Windows 完整；Linux x86_64 CI＋aarch64 實機；macOS 只有程式碼與單元測試），以及兩條已知限制。」（預覽是 spec v0.2 的 4.2、4.3 全文）
   - 未選：「精簡版」——「只寫支援 Windows 本機 NTFS、Linux／macOS 本機檔案系統，網路磁碟不支援；驗證範圍與已知限制放到實作紀錄，不放 README。」
3. 題目：「Linux 支援 spec 第 3.4 節：Linux／macOS 上，要不要在程式裡依檔案系統類型拒絕入場？（Windows 現在就以「本機固定 NTFS」擋掉網路磁碟與 FAT／exFAT）」
   - 選：「程式擋網路與 FAT（建議）」——「拒絕 NFS、SMB、sshfs 等網路與主機共享類型，以及 FAT／exFAT（HOME 回程的收據要 hardlink，這類磁碟本來就會擋 HOME）。副作用：Docker Desktop 掛主機資料夾（virtiofs／9p）與 WSL2 的 /mnt/c 也會被擋；Linux 主機上的 Docker 不受影響。」
   - 未選：「只擋網路磁碟」——「拒絕網路與主機共享類型；FAT／exFAT 放行（原艙可以出發，HOME 回程會受控拒絕，玩法不一致）。」；「程式不擋，只寫 README」——「程式不檢查檔案系統類型，README 寫「網路磁碟不支援」。放在網路磁碟上的伺服器可以出發，落盤保證不明。」
4. 題目：「Linux 支援 spec 第 6.2 節：你第 1 題說「Ubuntu CI（含 m7-validation 的 Ubuntu）連續綠之後」才改成必要檢查。「連續綠」要怎麼算？（m7-validation 只在 main、tag 或手動 dispatch 時跑，每次約 65 分鐘）」
   - 選：「3 次 push＋1 次重型（建議）」——「從 L2 起，連續 3 個改到程式或測試的 push，Ubuntu build 都第一次就綠（只改文件的 push 不算、也不打斷）；最後一個 SHA 手動 dispatch 重型 CI，m7-validation 的 Ubuntu 綠；同一個 SHA 在 Spark 上也綠。成立後先向你報告證據再改 build.yml。」
   - 未選：「更嚴：m7 連續兩次」——「同上，但 m7-validation 的 Ubuntu 要在兩個不同 SHA 的 dispatch 都綠（多跑一次約 65 分鐘的重型 CI）。」
5. 題目：「Linux 支援 spec 第 3.8 節：打開 Linux 入場會取代既有 binding spec 的條文——M2 spec 第 117 行「Windows NTFS 當前必驗」、第 119 行「非 Windows 在預檢拒絕」、第 121 行「保留 Ubuntu 受控拒絕契約」，M2 lateral spec 第 97 行「Windows NTFS 支援限制維持」，以及 M9 spec 第 1010 行的訊息字句。怎麼處理？」
   - 選：「三份 spec 文末加修訂（建議）」——「L3 在 M2 兩份 spec 與 M9 spec 的文末各加一條修訂，指向 Linux spec；正文不動。其餘契約（同一份資料讀回、完整 NBT、force、不保證跨檔原子與整機斷電）照舊。」
   - 未選：「先給我看修訂全文」——「L3 寫好修訂文字後先給你看，同意再 commit。」
6. 題目：「Linux 上的 HOME 回程（塌縮到宇宙後，從投影艙走回原艙）目前沒有任何 GameTest：M7 所有需要入場的案例都只在 Windows 跑。要不要把它加進 Spark 的人工 smoke？」
   - 選：「加進 smoke（建議）」——「smoke 在「入艙 → 走廊 → 喝牛奶返還 → 重啟」之後，再做一段「塌縮到宇宙 → 走 HOME 回到原艙」，約多 15 分鐘。仍是人工代操作，開始前會再問你。」
   - 未選：「不加，列已知限制」——「smoke 維持任務單的流程；README 與結案紀錄寫明 Linux 的 HOME 回程沒有驗證。」
7. 題目：「（選答）Ubuntu 改成必要檢查之後，要不要也在 Ubuntu 加「通過數不少於下限」的檢查（現在只有 Windows 有，防的是測試沒跑到卻綠燈）？這屬於新增 CI 檢查。」
   - 選：「不加（建議）」——「Linux 真跑的核心案例已改成「在 Linux 不能略過」，通過就代表真的跑過；剩下的風險是 JUnit 平台條件寫錯這類，小。省下維護一份 Ubuntu 下限的成本。」
   - 未選：「加」——「在 Ubuntu 的 build job 末尾跑 ci-results-check，核 JUnit 與 GameTest 的通過數下限（另維護 Ubuntu 專用的下限）。」

第 1～7 題是在 v0.2 窄審交回之前問的。窄審（C0／I2／M12）指出：第 2 題核准的 README 有一句「world 資料夾本身與它的上層可以是連結」在 Windows 上是錯的（Windows 從磁碟根逐層拒絕 junction，`WindowsPlayerCheckpointVerifier:69-82`）；spec 新加的「`playerdata` 和 world 同一個裝置」是新的拒絕條件卻沒問；第 3 題選項說明裡「Docker Desktop 會被擋」是推論，macOS 的 Docker Desktop 多半回 `fakeowner`／`fuse.grpcfuse`，通常不會被擋。controller 抽查第一點屬實後補問兩題（15:0x），都選建議項：

8. 題目：「Linux／macOS 上，如果 playerdata 是另一個掛載點（例如單獨 bind mount、btrfs 子卷、ZFS dataset，和 world 資料夾不在同一個裝置），要不要拒絕入場？這是我在 spec 裡自己加的條件，上一輪沒問到；對應 Windows 現在的「必須在同一個 volume」。world 資料夾本身是掛載點（Docker、主機商常見）不受影響。」
   - 選：「拒絕（建議）」——「playerdata 與 world 不在同一個裝置就拒絕入場，和連結同理：避免檢查點寫到 world 以外的地方。正常伺服器很少把 playerdata 單獨掛載（推論）。另外，讀不到檔案系統類型時（少數容器）也保守拒絕。」
   - 未選：「允許」——「只檢查連結，不檢查裝置；playerdata 單獨掛載也可以出發。讀不到檔案系統類型時仍保守拒絕。」
9. 題目：「更正：你剛核准的 README 提案有一句在 Windows 上是錯的。「world 資料夾本身與它的上層可以是連結」只對 Linux／macOS 成立；Windows 從磁碟根開始檢查，路徑上任何 junction 都會被拒（現行程式如此，不會改）。改成右邊分平台的寫法可以嗎？（另外順便改兩處：「原艙停在 READY」改「艙體停在 READY」涵蓋投影艙；macOS 改寫成「沒有任何實際執行，單元測試只在 Linux 上跑過」，避免被讀成在 macOS 跑過）」
   - 選：「照更正版（建議）」——「用右邊的分平台寫法。如果上一題選「允許」，就拿掉「或 playerdata 是另一個掛載點」這半句。已知限制兩條不變。」（預覽是 spec v1.0 的 4.2 全文）
   - 未選：「精簡成一句」——「拒絕情況只寫「網路磁碟、FAT／exFAT，以及存檔路徑上不被接受的連結或掛載點（細節見實作紀錄）」，不分平台列。」

controller 讀法：第 4 題的計數細節（L2 自己的 push 算第 1 次、紅燈歸零、「程式或測試」的範圍、湊不滿時延後而不做人為 commit）寫在 spec 6.2，屬於選項說明的補充，不改變所選的條件；第 6 題讓 V5 多一段 HOME。spec 依上述 9 題與窄審的 Minor 定為 v1.0（15:0x）。

### 無人職守授權（2026-12-16 15:2x）

L1 實作開始之後，使用者打字：「可以先確定spark你可以操作(全部授權)，因為這期間會進入無人職守遠端沒辦法現場操作」。controller 以測試機帳號只讀確認連線、記憶體、sudo 規則已刪、repo 取得、Java 與工具都可用之後，以 AskUserQuestion 問兩題，題目與選項由 controller 撰寫，兩題都選建議項：

1. 題目：「無人職守期間，L4 的 Linux dedicated server 人工 smoke 可以由我自己開始嗎？內容：Spark 上下載 Fabric API（maven.fabricmc.net）、第一次開服時 launcher 從 Mojang 下載原版 server.jar、代你寫 eula=true（同意 Minecraft EULA）；這台 Windows 用鍵盤滑鼠自動操作開發 client 連進去，跑「入艙 → 走廊 → 喝牛奶返還 → 重啟 → 塌縮 → HOME 回原艙」。期間不要遠端桌面連進這台電腦碰滑鼠鍵盤。」
   - 選：「授權，可以自己開始（建議）」——「L1～L3 的前置條件完成後就開始；上述下載與 eula=true 都視為你同意。結果照實記在 note，失敗或卡住就停在安全狀態等你。」
   - 未選：「等我回來再開始」——「L4 的準備（release JAR、設定檔）可以先做，但不下載、不開服、不代操作 client；L1～L3 照做。」
2. 題目：「Ubuntu 改成必要檢查（拿掉 build.yml 兩處 continue-on-error）你第 1 題已授權，但規定「改之前先報告連續綠的證據」。無人職守期間條件成立的話怎麼辦？」
   - 選：「成立就改，證據記在 note（建議）」——「三項條件都成立就改 build.yml 與 AGENTS，證據（三個 SHA、各自的 Ubuntu run、重型 CI、Spark 結果）先寫進 note 再改，你回來看摘要。」
   - 未選：「等我看過證據再改」——「條件成立就停在報告，build.yml 不動，等你回來確認。」

controller 讀法：「全部授權」是測試機上的操作（以測試機帳號下載、建置、開關伺服器、建立與刪除自己的測試資料夾）；不含 sudo、不碰測試機上其他服務。合併 main、打 tag、刪除工作樹仍要另問。測試機若重開機而其他服務重新佔用記憶體，跳過測試機的驗證並照實記錄，其他工作照做。

### 下一步

plan v1.0 `docs/superpowers/plans/2026-12-16-linux-server.md` 已寫好：一席審查 C0／I2／M16，I-1（草稿把測試機的連線資訊寫進要 commit 的檔，commit 前已拿掉）與 I-2（L4 的下載來源、授權與操作細節）已修，Minor 全部處理。下一步 L1（高風險，兩席審查）。

## L1 結案（2026-12-16）

- 改動：`54f920c` 加單一平台判斷點 `CheckpointPlatform` 與 `PosixPlayerCheckpointVerifier`，改寫 5 處必紅斷言。審查修正 commit：checkpoint 分派加 `default` 失敗關閉、`readFully` 讀到 0 位元組就失敗、checkpoint 的目錄 fsync 失敗時撤銷預檢記憶、WARN 不重複列原因、4 處過時註解。
- Step 0：行號在 `f2e0186` 與 spec 相符；沒有 codec、NBT、schema 改動。L1 之後 M2 `:1874` 以下行號 +6。
- 5.4 清單：`_windows` 直接略過 M2 38、M4CandidateDoor 26、M5Collapse 8、M5UniversePassage 1；經 helper 略過 nativeExpiry 2、projectionBoundary 2、invalidSource 2、sharedEntry 4、lateralGeometry 4、cohortWalk 4；沒有字尾、Linux 也略過的是 M2 的 `m9_corridor_pages_alloy_entrance_decorated` 與 8 個 `m9_reject_*`，以及 `M6UniverseGameTests:43/48/366/387/407`。
- Windows Tier 1（`54f920c`）：JUnit 1546（失敗 0、略過 12）、JAR 檢查 PASS、default 209、M5 110、M7 Main 36／Corridor 28／Entry 15／ExploreEntry 18，全部通過。
- CI run 49749137622（`54f920c`）：`windows-native` success；Ubuntu（x86_64）`build` 第一次就綠，`clean build` 2m34s、default 209、M5 110（10m15s，原本紅的 `m5_universe_m9_old_timeout_vs_close_timeout_first` 轉綠）、M6 1＋35；Posix 類別 10＋2 案實際執行，檔案系統 `ext4`。
- Spark（aarch64，Temurin 21.0.13.1，`54f920c`）：JUnit 1546（失敗 0、略過 28，Posix 10＋2、Rules 5 實際執行）、default 209、M5 110（含目標案），檔案系統 `ext4`。負控：拿掉完整 NBT 比對紅 2 案；拿掉一般檔案檢查紅 2 案（連結、FIFO）。
- 審查：規格席 C0／I0／M4，技術席 C0／I0／M7。
  - 沒修：規格席 M-3（關 channel 的例外沒帶步驟名，仍失敗關閉）、技術席 M5／M6（不支援平台的 checkpoint 分支、檔案系統類型的接線沒有整合測試；已知取捨）。
  - 技術席 M4 移到 L2：三處以 `nativeCheckpointPlatform()` 決定預期的測試，比照 [D-5]，在 Windows 或 Linux 上查詢為 false 就判失敗。
- 已知遺留（技術席 M7，推論）：同一掛載點有堆疊（例如 autofs 自動掛 NFS）時，`getFileStore().type()` 可能回 `autofs`，NFS 沒被擋；屬 spec 第 9 節第 5 點。

## L2 結案（2026-12-16）

- 改動：`41d1e90` 新增 testmod `NativeCheckpointCases`（spec 5.3 [D-5]：查詢為真就跑、先斷言預檢通過；Windows 或 Linux 上查詢為假直接失敗）。三個核心案例改用它；L1 技術席 M4 的三處（`assertCheckpointPlatformContract`、M7Rearm 兩處 witness、`departedThenTeardown`）改用 `expected()`。`aab5f79` 只改註解與說明（審查 Minor）。
- Windows Tier 1（`41d1e90` 的內容）：JUnit 1546（失敗 0、略過 12）、default 209、M5 110（到期案 catalog 增量 1）、M7 Corridor 28，全部通過。
- Ubuntu CI（x86_64）：`41d1e90` run 49756686557 的 `build` 第一次就綠。三案通過：喝藥 2.7 s、走廊接縫 35.2 s、到期 16.5 s。M5 步驟 9 分 07 秒。`windows-native` success。
- Spark（aarch64）：`41d1e90` 與 `aab5f79` 的 build、default 209、M5 110 都綠，三案通過。
- 審查一席：C0／I0／M1（4 處註解說的還是「只在 Windows 跑」），已在 `aab5f79` 修正。
- `aab5f79` run 49758963810 的 Ubuntu `build` 紅：M5 的 `prepare_waits_while_another_projection_write_is_unconfirmed` 以 `M5_T12A_FIXTURE`（實體還沒從磁碟讀回）失敗。
  - 同一份程式在 `41d1e90` 的 Ubuntu 與兩次 Spark 都綠，batch 也排在 L2 打開的到期案之前，判斷是偶發。
  - 原因（推論）：這個 fixture 在收斂的那一個 tick 就斷言非同步的實體讀回已完成，沒有等。慢的 runner（M5 各案時間總和 533 s，綠的那次是 450 s）會失敗。
  - 修法：比照同類的 `prepare_new_runs_the_destination_side_then_opens_the_passage`，改成有界等待（最多 200 tick），保留仍然擋著第一次寫入。`tickLimit` 與產品行為的斷言都不改。
  - 結果：
    - `c223647` 是修正本身；`319694a` 處理一席審查的三項 Minor（C0／I0／M3）：等待上限改取 200 與剩餘預算的較小者、清場前加 `clearedBeforeFirstWrite`、逾時標籤改成 `TEST_BUDGET`。
    - Windows：JUnit 1546、M5 110。
    - Ubuntu：`ea52afa` 與 `319694a` 的 `build` 都綠。
    - Spark：`ea52afa` 綠。

## L3 結案（第一部分：字句、README、spec 修訂；2026-12-16）

- 改動：`0c56a24` lang 兩句照 spec 4.1，`M9LangTest` 同步；README 改成 spec 4.2 的「支援平台」段與 4.3 的已知限制（hardlink 說法一併更正）；M2、M2 lateral、M9 三份 spec 文末加修訂，正文不動。
- Windows：JUnit 1546（失敗 0、略過 12）。Ubuntu CI run 49757601820 的 `build` 第一次就綠，M5 步驟 9 分 38 秒。
- 審查一席：C0／I0／M3。
  - 已修：README 第 102 行「入場會被拒」改成「出發會被拒」；lateral 修訂引號裡的字串照原文（沒有空格）；「已知限制」標籤改成粗體。
  - 沒改：M-2，舊段落舉了「玩家檔是連結」要到 checkpoint 才發現的例子，使用者核准的新句沒有沿用。README 維持核准字句，結案時一併問使用者要不要補。
- 6.2 計數：`41d1e90` 第 1 次綠、`0c56a24` 第 2 次綠、`aab5f79` 紅，歸零。從修這個偶發的 push 重新算第 1 次；之後要等自然出現的程式 push，不做人為 commit。

## L4 結案：Spark dedicated server smoke（2026-12-16，Claude 代操作，Ben 授權）

- 授權：無人職守授權第 1 題（15:28）。代操作員（子代理）分兩段，17:03～17:36 依 controller 的派工說明執行；controller 抽查伺服器 log。
- 環境：
  - 伺服器：Spark（aarch64、Temurin 21.0.13.1），Fabric server launcher 1.1.2、Fabric API 0.102.0+1.21，release JAR 由 `0c56a24` 建置（`src/main` 之後沒有再改），SHA-256 `4281CF0C…4CCC`，JAR 檢查 PASS，兩端雜湊相同。
  - 設定：`online-mode=false`、白名單 QC_A／QC_B、QC_A 是 op、難度和平；新世界、預設地形；42 個 mod，沒有 testmod。
  - client：Windows 工作樹的 `runClient`，以 `--quickPlayMultiplayer` 連入。
- 結果，V5 兩點都 PASS：
  1. 入艙 → 走廊（換到第 2 頁）→ 喝牛奶整組返還 → SIGTERM 停服、重開 → 讀回：位置與物品逐格相同。
  2. 再入場 → 選側門（第 1 扇抽到 SOURCE，第 2 扇是新宇宙）→ 穿 A 的膜到 U，畫面顯示「你已進入新的宇宙。」→ 給 B 供電、從 B 出發 → 點 HOME 門 → 穿 B 的膜，畫面顯示「已回到原本世界。」：XYZ 與 yaw 和穿 A 的膜時相同，物品只差喝掉的 2 瓶藥水。
- 伺服器 log：沒有任何含「checkpoint」的 WARN 或 ERROR，只有兩行回程收尾的 INFO。沒有 ERROR。WARN 有：離線模式警告、`/tp` 與旁觀模式造成的 moved too quickly，以及 SOURCE 塌縮完成時一則「Can't keep up!」（2506 ms）。最後這則是 spec 第 9 節第 10 點的觀察，原因沒有查。
- 偏差：
  - 停服時 log 沒有 Stopping 或 Saving 行，console 有「Unable to register Log4j shutdown hook because JVM is shutting down」。存檔的 mtime 證明停服時有存檔。
  - 掃描平地時用了剪貼簿貼指令。
  - 等待加入伺服器時比對英文字串，第一次閒置約 3 分鐘。
- 證據在 repo 外 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-16-linux\`（兩份派工說明、`notes.md`、47 張截圖、client 與 Gradle log）。測試機上的世界與 log 在 smoke 資料夾，伺服器已停。README 支援平台段的 aarch64 一句照 spec 4.2 改成「實機自動測試與伺服器實測」。
