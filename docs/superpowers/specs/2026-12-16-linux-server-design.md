# Linux dedicated server 支援：設計

- 日期：2026-12-16。分支 `codex/linux-server`（工作樹 `.worktrees/linux-server`），程式與 main `8002b6e` 相同。
- 狀態：**v1.0**（2026-12-16 15:0x 採用）。使用者以 AskUserQuestion 回答 9 題，都選建議項，原文在 Linux note 的「spec 裁示」節：
  - 第 1～7 題（14:4x）：訊息字句、README、檔案系統拒絕清單、「連續綠」的定義、三份 spec 文末加修訂、HOME 加進 smoke、Ubuntu 不加通過數下限；
  - 第 8、9 題（15:0x）：`playerdata` 單獨掛載也拒絕、README 改成分平台的更正版。
- 審查紀錄：
  - v0.1 兩席：規格席 C0／I6／M9，技術席 C0／I4／M13（重疊 2 項）。controller 抽查屬實後全部處理成 v0.2。
  - v0.2 窄審：C0／I2／M12。I-1（README 有一句在 Windows 上是錯的）與 I-2（同裝置檢查沒問使用者）已再問使用者（第 8、9 題）；Minor 全部處理成本版。
  - 第 1～7 題是在 v0.2 窄審交回之前問的；窄審指出第 2 題的 README 有錯、第 3 題的 Docker Desktop 副作用是推論，所以補問第 9 題，第 3 題的副作用說明在 3.4 更正。
- 範圍的唯一來源：Linux note `docs/implementation-notes/2026-12-16-linux-server.md` 的「範圍裁示原文（6 題）」與「spec 裁示」，以及使用者 2026-12-15 貼的任務單（第 1 節有摘要）。
- 本文的「推論」都是讀碼推得，沒有實跑。程式行號以本工作樹為準，省略 `src/main/java/dev/quantumchamber/` 前綴；plan Step 0 會逐條再核一次。
- 本文沒寫到的 M1～M10 契約一律維持原樣；本文取代的既有條文集中列在 3.8。

## 0. 來源標記

- `[Q1]`～`[Q6]`：開工 6 題。
  - [Q1]：分階段改成擋合併；Linux 入場打開、Ubuntu CI（含 `m7-validation` 的 Ubuntu）連續綠之後，Ubuntu 才變成必要檢查。
  - [Q2]：存檔根以上的符號連結允許，以內拒絕。
  - [Q3]：macOS 一起開放；只有程式碼與 JUnit 驗證，沒有實機與 CI。
  - [Q4]：訊息改成不綁平台的通用句，英文同步；README 寫明支援範圍；確切字句給使用者看過再定。
  - [Q5]：smoke 用離線模式＋白名單（QC_A、QC_B），只開在區網。
  - [Q6]：不加 arm64 CI；aarch64 由 Spark 驗，結案時寫明兩邊各驗了什麼。
- `[S1]`～`[S9]`：spec 層級 9 題（note 的「spec 裁示」節）。
  - [S1]：訊息照 4.1。[S2]：README 照 4.2、4.3（後由 [S9] 更正）。[S3]：程式擋網路與 FAT（3.4）。[S4]：「連續綠」照 6.2。[S5]：三份 spec 文末加修訂（3.8）。[S6]：HOME 加進 smoke（V5）。[S7]：Ubuntu 不加通過數下限。[S8]：`playerdata` 單獨掛載也拒絕（3.3）。[S9]：README 分平台的更正版（4.2）。
- `[T]`：2026-12-15 任務單。
- `[D-n]`：controller 的技術決定，不是使用者裁示。理由在第 10 節。

## 1. 範圍

### 1.1 要做

- 玩家原生 checkpoint 在 Linux 與 macOS 上改用純 `java.nio` 的 POSIX 驗證，讓入場預檢與入場後的 checkpoint 都能通過。[T][Q3]
- `PlayerCheckpointStore` 只留一個平台判斷點：Windows 走原本的 verifier，Linux／macOS 走 POSIX verifier，其他平台照舊保守拒絕。Windows 的程式路徑逐字不變。[T]
- POSIX 這邊在程式裡拒絕網路與 FAT／exFAT 類的檔案系統 [S3]，以及單獨掛載的 `playerdata` [S8]。
- 出發被拒的「平台」訊息改成通用句，README 改寫支援平台與已知限制。[Q4][S1][S9]
- 改寫斷言「Linux 一定被拒」或「只有 Windows 會出發」的既有測試；選幾個入場、走廊、返還、原艙通道的核心案例在 Linux 真跑。[T]
- Ubuntu CI 連續綠之後，把 Ubuntu 的兩個 job 改成必要檢查。[Q1][S4]
- 在 Spark（Linux aarch64）跑同一套 Gradle 測試，並做一次 dedicated server 人工 smoke（含 HOME 回程）。[Q5][Q6][S6]

### 1.2 不做

- 不改存檔格式。L1～L3 會改的檔案（第 7 節）都不在 `persistence/` 的編解碼裡，也沒有改任何 NBT 欄位或 schema 版本（plan Step 0 再核）。
- 不改 journal、catalog、收據檔的寫法，也不改 `HomeClosure`／`HomeRootFence`／`HomeRootTickets`。[T]
- T4 的 testmod 檔（`M7HomeClosureGameTests` 等）不改。`M7HomeClosureGameTests` 是可攜案例，會在 Ubuntu 的 Main 段跑；打開入場之後如果它在 Linux 變紅，要改它必須先問使用者。
- 不移植 Windows 的祖先目錄 HANDLE 鎖定（ABA 防護），列為已知限制。[T]
- 不加 arm64 CI、macOS CI，也不在 Ubuntu 加通過數下限的檢查。[Q6][Q3][S7]
- 5.4 列的 `_windows` 與其他平台略過案例維持原樣。[T]
- 不新增 SelfTest、hash 證據鏈或原始碼正則守門。判定以 Gradle exit code 與 JUnit／GameTest XML 為準。[T]

## 2. 現況（讀碼事實）

- 入場預檢：`superposition/SuperpositionSessionManager.java:564`（`startHome`，投影艙／當站出發）與 `:1394`（原艙出發）呼叫 `checkpointCapable()`（`:1432-1444`），它呼叫 `PlayerCheckpointStore.unsupportedReason(server)`；有原因就以 `StartRejection.PLATFORM_UNSUPPORTED` 拒絕，同一原因只記一次 WARN（`:1440`「玩家原生 checkpoint 能力預檢未通過…」），恢復時記一次 INFO。協調器每 20 tick 重試一次出發（`ChamberControllerBlock:45`），所以預檢會反覆執行。
- `persistence/PlayerCheckpointStore.java:29` 與 `:69`：非 Windows 一律回 `NON_WINDOWS`（「checkpoint 尚未驗證非 Windows 平台，保守拒絕」）。
- `persistence/WindowsPlayerCheckpointVerifier.java`：從 volume root 逐層持有目錄 HANDLE（`:69-82`，每層經 `pin()` 拒絕 reparse point，封住祖先 junction ABA），要求本機固定 NTFS、同一 volume；玩家檔要求 1 B～64 MiB，同一 HANDLE 讀出、比對完整 NBT、`FlushFileBuffers`、再讀一次比對位元組，每一步之後重核 namespace。不檢查 hardlink（`WindowsCheckpointNative` 讀了 `links` 欄位但沒有用）。
- 原版存檔（Yarn 1.21 `PlayerSaveHandler.savePlayerData`，技術席以 javap 核對）：在 playerdata 建暫存檔、`NbtIo.writeCompressed`（帶 SYNC），再 `Util.backupAndReplace`（刪 `.dat_old` → `.dat` 改名為 `.dat_old` → 暫存檔改名為 `.dat`）。每次存檔都是新的 inode。
- 原版開服（dedicated server 的 `LevelStorage.createSession` → `SymlinkFinder`，窄審以 javap 核對）：world 根目錄本身是連結時跟過去；world 裡面有連結、又不在 `allowed_symlinks.txt` 時直接拒絕開服。[Q2] 和原版的行為一致。
- `persistence/HomeReceiptStore.java:22-55`：已有的 POSIX 寫法範本。存檔根先 `toRealPath()`，往下每一層 `readAttributes(NOFOLLOW_LINKS)` 必須是普通目錄、不是連結，而且 `toRealPath()` 等於自己。收據以 hardlink 發布（`:83`、`:105`），HOME 出發時 `SessionRecoveryState:788` 會核收據。
- dedicated server 的 playerdata 是相對路徑 `./world/playerdata`（Ubuntu CI 與 Spark 的 log 都是這樣）。
- 原版 1.21 server 自帶 JNA 5.14.0，`Platform.isWindows()` 在 Linux dedicated server 上可用。
- 測試接縫：`gametest/mixin/CheckpointPlatformFaultMixin.java` 把 `PlayerCheckpointStore` 內所有 `Platform.isWindows()` 改成「平台模擬開著就回 false」。使用者：default 的 `M2CorridorGameTests:1874`、`:2350`、`:2404`、`:2438`；M7 的 `M7ExploreDepartureGameTests:777/810/853/896`（ExploreEntry 段）、`M7HomeCorridorGameTests:447`（Corridor 段）、`M7HomeEntryGameTests:856`（Entry 段）。M9 spec V09 靠它造出 PLATFORM_UNSUPPORTED。它不是 T4 檔。
- M7 的平台 batch 篩選：`gametest/mixin/M4LegacyGameTestFilterMixin.java:47-48`，`_windows` 結尾的 batch 只在 Windows 註冊，`_ubuntu` 結尾的只在非 Windows 註冊。
- Linux 現況（12-15 Spark 基準與 Ubuntu CI）：JUnit 全過、default GameTest 199/199、M5 只有 `m5_universe_m9_old_timeout_vs_close_timeout_first` 失敗；原因是逾時之後親手關門觸發新入場，Linux 以平台拒絕送出提示。

## 3. 設計

### 3.1 單一平台判斷點 [D-1]

`PlayerCheckpointStore` 新增一個方法，回傳三種結果之一（結果的型別是 public，testmod 的 mixin 要看得到）：

| 結果 | 條件 | 預檢 `unsupportedReason` | checkpoint `verifyAndForce` |
|---|---|---|---|
| WINDOWS | `Platform.isWindows()` | 原本的 Windows 程式碼，逐字不變 | 原本的 Windows 程式碼，逐字不變 |
| POSIX | `Platform.isLinux()` 或 `Platform.isMac()` | `PosixPlayerCheckpointVerifier.verifyDirectory` | `PosixPlayerCheckpointVerifier.verify` |
| UNSUPPORTED | 其他 | 回不支援的原因 | 丟 `IOException`（同一原因） |

- 這是 `PlayerCheckpointStore` 裡唯一呼叫 `Platform.isXxx()` 的地方。正式程式另外兩處 `Platform.isWindows()`（`HomeReceiptStore:51`、`WindowsPlayerCheckpointVerifier:85`）不動。
- UNSUPPORTED 的原因改成「checkpoint 尚未支援這個平台（os.name=…），保守拒絕」，取代 `NON_WINDOWS`。這句只出現在伺服器 log。
- 另提供 `public static boolean` 查詢（結果不是 UNSUPPORTED），給 testmod 判斷「這個平台會不會出發」。它經過同一個判斷點，所以平台模擬開著時回 false；這是預期行為（模擬的就是不支援的平台）。
- `checkpointCapable` 的說明（`SuperpositionSessionManager:1428-1431`「只開目錄 metadata HANDLE，成本小」）改寫成兩個平台都適用的說法。

### 3.2 測試接縫 [D-2]

`CheckpointPlatformFaultMixin` 改成在 3.1 的判斷點開頭注入：平台模擬開著時直接回 UNSUPPORTED。

- 理由：沿用改寫 `Platform.isWindows()` 的做法，Windows 上模擬開著時 `isLinux()`、`isMac()` 也是 false，仍會得到 UNSUPPORTED；但在 Linux 上模擬完全沒作用，`unsupported_checkpoint_platform_rejects_start_without_residue`（兩平台都跑）就會紅。改攔判斷點之後兩個平台一致。
- 上列平台模擬的使用者在 Windows 上得到的結果與 `consulted` 計數都不變（技術席讀碼確認）。
- `CheckpointPlatformFault` 的類別說明同步改寫。

### 3.3 POSIX 驗證：`persistence/PosixPlayerCheckpointVerifier`（新類別）[T]

類別名稱不可含 Probe（CI 的 JAR 檢查）。只用 `java.nio`，不用 JNA。

**原則**：checkpoint 會做的系統性操作（目錄 fsync、檔案系統類型、同裝置），預檢都先做過。理由：預檢通過、入場之後 checkpoint 卻每次都失敗，會讓整組卡在 RETURNING（M1～M4 整合審查的 F-PLATFORM；M2 spec 第 119 行就是為此加的預檢）。

**目錄鏈**（`verifyDirectory(playerdata)`；`verify` 的第 1 步也跑它，但不做第 6 步）：
1. 路徑必須屬於預設檔案系統（比照 Windows `:85`）。`abs = playerdata.toAbsolutePath()`，不先 `normalize()`，讓 `..` 交給系統解析。最後一段名稱必須存在、而且不是 `.` 或 `..`。
2. `saveReal = abs.getParent().toRealPath()`。存檔根本身與它的上層可以是連結。[Q2]
3. `target = saveReal.resolve(最後一段名稱)`。從 `saveReal` 往下到 `target` 的每一層：`readAttributes(NOFOLLOW_LINKS)` 必須是目錄、不是連結、不是 other；`toRealPath()` 等於這一層的路徑。[Q2]
4. 同裝置：每一層的 `unix:dev` 必須等於 `saveReal` 的 `unix:dev`。擋住存檔裡的 bind mount、btrfs 子卷、ZFS dataset，對應 Windows 的「同一個 volume」。[S8]
5. 檔案系統類型：`Files.getFileStore(target).type()` 落在 3.4 的拒絕清單就拒絕；`getFileStore` 丟例外也拒絕。[S3][S8]
6. 目錄 fsync 可用：以 `READ` 開 `target` 的 `FileChannel` 再 `force(true)`。成功之後，以 `(saveReal, target 的 fileKey)` 為鍵記在記憶體裡，同一個程序之後的預檢跳過這一步（第 1～5 步每次都做）。[D-10]
7. 不建立任何目錄、不開任何玩家檔。

**玩家檔（`verify(path, expected)`）**：
1. 對 `path.getParent()` 跑目錄鏈第 1～5 步；之後的玩家檔路徑一律以 `target` 加檔名為基準，不再用原本的相對路徑。
2. 開檔之前先 `readAttributes(NOFOLLOW_LINKS)`：必須是一般檔案（不是連結、FIFO、裝置），大小 1 B～64 MiB，`fileKey()` 不是 null。開檔前檢查的理由：對 FIFO 開讀會卡住伺服器執行緒。
3. 以 `READ` 加 `NOFOLLOW_LINKS` 開 `FileChannel`。`channel.size()` 要等於第 2 步的大小；讀完整個檔案。
4. 讀完之後再 `readAttributes(NOFOLLOW_LINKS)`：`fileKey()`（裝置＋inode）與大小都要和第 2 步相同。這是路徑層級的再核，不是開檔之後的 fd 身分（M2 spec 第 117 行「不以 path-key ABA 假說充當 fd identity」），所以 ABA 列在已知限制。
5. 解壓 NBT，完整 NBT 必須等於 `expected`（含其他 mod 的欄位）。
6. `channel.force(true)`。
7. 從同一個 channel 的位置 0 再讀一次，位元組必須和第 3 步相同。
8. 對 `target` 目錄 fsync（每次都做，不用第 6 步的記憶），讓原版 rename 寫進目錄的那一筆落盤。失敗就是 checkpoint 失敗，不吞掉。
9. 最後再做一次第 4 步。

每位玩家的 checkpoint 因此是一次檔案 fsync 加一次目錄 fsync。失敗一律丟 `IOException`，訊息寫明是哪一步；`RuntimeException` 包成 `IOException`（比照 Windows verifier）。

### 3.4 檔案系統拒絕清單 [S3]

Windows 以「本機固定 NTFS」同時擋掉網路磁碟與 FAT／exFAT。POSIX 這邊用類型清單做到同樣的範圍：

- 網路或主機共享：`nfs`、`nfs4`、`cifs`、`smb3`、`smbfs`、`afpfs`、`webdav`、`afs`、`ceph`、`fuse.ceph-fuse`、`fuse.glusterfs`、`fuse.sshfs`、`lustre`、`gpfs`、`beegfs`、`9p`、`drvfs`、`vboxsf`、`virtiofs`。
- 不支援 hardlink 的：`vfat`、`msdos`、`exfat`。理由：原艙出發成功、塌縮之後，從投影艙走 HOME 回去時要以 hardlink 發布收據；在這類檔案系統上會一直以「紀錄寫不進去」被拒（`SessionRecoveryState:788`）。所以一開始就擋。
- 其他類型（ext4、xfs、btrfs、zfs、overlay、tmpfs、apfs、hfs 等）都允許。
- 判斷寫成純函式，JUnit 在所有平台都跑。Linux 與 macOS 實際回傳的字串由 plan 實測（Spark 與 Ubuntu CI 上各記一次）。
- 副作用（更正第 3 題選項說明的推論）：WSL2 的 `/mnt/c`（`9p`／`drvfs`）會被擋。macOS 上 Docker Desktop 掛主機資料夾時，類型多半是 `fakeowner` 或 `fuse.grpcfuse`，不在清單內，所以通常不會被擋（推論）。Linux 主機上的 Docker（overlay 或 bind mount 本機磁碟）不受影響。

### 3.5 hardlink

不檢查玩家檔的 hardlink。原版每次存檔都把新的 inode 改名進來，hardlink 不會讓 checkpoint 寫到存檔以外；任務單也沒有要求。README 原本說 hardlink「要到入場後的 checkpoint 才會發現」，但 Windows verifier 其實不檢查，L3 改寫 README 時一併更正。

### 3.6 macOS [Q3]

- 和 Linux 走同一個 POSIX verifier。
- 依 JDK-8080589，JDK 9 起 macOS 的 `FileChannel.force` 改用 `fcntl(F_FULLFSYNC)`；JDK-8232861 讓非本機檔案系統退回 `fsync`。本機檔案系統不支援 `F_FULLFSYNC` 時可能直接失敗（推論，沒有讀 JDK 原始碼核對）。預檢的目錄 fsync 走同一個呼叫，所以這種情況會在預檢被受控拒絕，不會讓玩家卡在走廊。
- macOS 沒有實機、沒有 CI。POSIX verifier 的邏輯在 Linux 上由 JUnit 與 GameTest 驗過；macOS 特有的行為（APFS 預設不分大小寫時 `toRealPath()` 的回傳、目錄 fd 的 `F_FULLFSYNC`）沒有實際執行過，列為已知限制。

### 3.7 不改的部分

- `SuperpositionSessionManager` 的預檢呼叫點、WARN 與 INFO 的去重、`StartRejection` 類別都不變（只改 3.1 提到的說明文字）。
- `HomeReceiptStore`、journal、catalog、ledger、discovery、`CandidateEntropyState` 的寫法都不變（斷電窗口見第 9 節）。

### 3.8 本文取代的既有條文 [S5]

| 條文 | 原文要點 | 改成 |
|---|---|---|
| M2 spec `2026-09-17-m2-powered-corridor-design.md` 第 117 行 | 「Windows NTFS 當前必驗；其他平台不以 path-key ABA 假說充當 fd identity」 | Linux／macOS 以 3.3 的 POSIX 驗證提供 checkpoint；path-key 只做路徑層級再核，ABA 列已知限制。其餘（同一份資料讀回、完整 NBT、force、不跨檔原子／不保證斷電）照舊 |
| 同檔第 119 行 | 非 Windows 在 `start()` 預檢受控拒絕 | 只有 3.1 的 UNSUPPORTED 平台、或 POSIX／Windows 預檢不通過時才拒絕 |
| 同檔第 121 行 | 「平台測試必須保留 Ubuntu 基礎建置與受控拒絕契約」 | Ubuntu 改驗 POSIX 入場成功；受控拒絕改由平台模擬在兩個平台驗 |
| M2 lateral spec `2026-09-18-m2-lateral-buff-maintained-design.md` 第 97 行 | 「Windows NTFS 支援限制維持」 | 支援範圍照本文 |
| M9 spec 第 1010 行 | 平台訊息的中英文字句 | 照 4.1 |

L3 在這三份 spec 文末各加一條修訂，指向本文；正文不動。測試分層 spec 第 92 行「仍有效：只以 Windows 驗證、Ubuntu 不採計」是 [Q1] 已裁示的政策，6.2 落實時在那份 spec 文末同樣加一條修訂。

## 4. 玩家可見字句與 README [Q4]

### 4.1 出發被拒的訊息 [S1]

key `message.quantumchamber.m9.start_rejected.platform_unsupported` 不改：

| | 現在 | 改成 |
|---|---|---|
| zh_tw | 存檔所在的磁碟不支援量子旅行（需要 Windows 本機 NTFS），不能出發。 | 存檔所在的磁碟或系統不支援量子旅行，不能出發。 |
| en_us | This save's drive does not support quantum travel (a local Windows NTFS drive is required). | This save's drive or system does not support quantum travel. |

同步改：`M9LangTest:62`（逐字比對）、README 第 247 行（M9 提示字句表）。

### 4.2 README 的支援平台段 [S9]（取代 M1.2 節「非 Windows …拒絕入場」那段與 M7 節第 102 行）

> **支援平台**：存檔（單人或伺服器的 world 資料夾）要放在以下任一處，量子旅行才能出發：
> - Windows 的本機 NTFS 磁碟；
> - Linux 或 macOS 的本機檔案系統。
>
> 以下情況出發會被拒，艙體停在 READY，伺服器 log 有一則 WARN：
> - 網路磁碟（SMB、NFS 等），以及 FAT／exFAT 等不支援 hardlink 的磁碟；
> - Windows：非 NTFS 或卸除式磁碟，或從磁碟根到 `playerdata` 的路徑上有 junction 或連結（例如部分雲端同步資料夾）；
> - Linux／macOS：world 資料夾裡面到 `playerdata` 這一段有連結，或 `playerdata` 是另一個掛載點。world 資料夾本身與它的上層可以是連結（Docker、主機商常這樣掛載）。
>
> 玩家檔本身的問題（超過 64 MiB、損壞）要到入場後的 checkpoint 才會發現，這時會照返還流程處理。
>
> 驗證範圍：Windows 由 CI 與本機完整驗證；Linux 在 x86_64（GitHub CI）與 aarch64（實機自動測試）驗過；macOS 沒有任何實際執行，單元測試只在 Linux 上跑過。

L4 smoke 完成之後，「aarch64（實機自動測試）」改成「aarch64（實機自動測試與伺服器實測）」。

### 4.3 README 的已知限制 [S2]（加在支援平台段之後）

> - Linux／macOS：檢查和寫入之間，如果有人把 world 資料夾裡面的目錄或玩家檔換掉，不一定會被發現。伺服器主機本身視為可信任的環境。
> - 所有平台：整台主機斷電（不是程式當掉）時，不保證最後幾秒寫入的存檔資料與玩家檔都已經落盤。

## 5. 測試

### 5.1 新增 JUnit

`persistence/PosixPlayerCheckpointVerifierTest`，`@EnabledOnOs({LINUX, MAC})`（Ubuntu CI 與 Spark 會跑，Windows 本機略過）：
- 正例：預檢通過、checkpoint 通過；預檢不建立任何檔案。
- 存檔根是連結、存檔根的上層是連結：都通過（[Q2]）。
- playerdata 是連結：拒絕（[Q2]）。
- 玩家檔是連結：拒絕。
- 玩家檔是 FIFO（`mkfifo` 建立）：拒絕，而且不卡住。用 `assertTimeoutPreemptively`，finally 以讀寫模式開 FIFO 解除可能的阻塞。
- 大小 0 與超過 64 MiB（稀疏檔）：拒絕。
- NBT 不相等（含其他 mod 欄位不同）、只有 `.dat_old`、內容損壞：拒絕，比照 `PlayerCheckpointStoreTest` 的三案。
- 相對路徑（從 cwd relativize 到 @TempDir，會含 `..`）：通過。
- 同裝置（只在 Linux）：`verifyDirectory(Path.of("/proc"))`（存檔根是 `/`，procfs 的 `st_dev` 不同）被同裝置那一條拒絕。因此同裝置檢查排在檔案系統類型之前，失敗訊息要能分辨是哪一條。

所有平台都跑的純函式測試：
- 平台判斷（三種結果）；
- 3.4 的拒絕清單。

### 5.2 改寫必紅的既有斷言（L1）

| 位置 | 現在 | 改成 |
|---|---|---|
| JUnit `NonWindowsPlayerCheckpointStoreTest` | 非 Windows 必須拒絕 | 改名 `PosixPlayerCheckpointStoreTest`：Linux／macOS 上預檢與 checkpoint 都通過 |
| `M2CorridorGameTests:1914`、`:1916` | Linux 的 WARN 數「至多 1」、原因含「非 Windows」 | 平台模擬在兩個平台都生效：先把去重記號清成 null（把 `M7RearmGameTests:358` 的 private `CheckpointMemo` 抽成共用 helper），WARN 恰一則、原因含「尚未支援這個平台」 |
| `M2CorridorGameTests:4406-4420` | 非 Windows 必須拒絕 | 支援的平台都要 `saveAndVerify` 成功；UNSUPPORTED 平台仍要受控拒絕 |
| `M7HomeSpikeGameTests:17`、`:46` | Ubuntu 必須拒絕 | 改名為 Ubuntu 入場成功（同 Windows 案的 `formalPlatform(true)`）；batch 名稱保留 `_ubuntu` 結尾；`m7-inventory.json` 的 `ubuntu` 清單同步改名 |
| `M7RearmGameTests:141`、`:149` | 只有 Windows 會出發 | 改用 3.1 的查詢 |
| `M9PrepareTimeoutSupport:179` | 只有 Windows 會出發 | 改用 3.1 的查詢；`m5_universe_m9_old_timeout_vs_close_timeout_first` 因此在 Linux 轉綠（`m5_universe_m9_old_prepare_timeout_cancels` 也走這條） |

註解與說明文字（「非 Windows 受控拒絕」等）一併改寫成現況，位置以 plan Step 0 的 grep 為準。審查列出的有：`CheckpointPlatformFault:7-8`、`M2CorridorGameTests:1858`、`:1913`、`:1992`、`:2123`、`:2239`、`:2260`、`M4CandidateDoorGameTests:40`、`M7RearmGameTests:110`、`:116`、`:140`、`:306`、`:356`、`M9PrepareTimeoutSupport:171`、`M9StartRejectionSupport:212`、`M5UniversePassageGameTests:198`、`:1706`、`:1880`、`PassageService:380`、`PlayerCheckpointStore:19-23`、`SuperpositionSessionManager:1428-1431`、`ci-results-check.ps1:6`。

### 5.3 在 Linux 真跑的核心案例（L2）[T]

任務單要求「M2 入場、返還、M5 原艙通道各 1～2 案」：

| 類別 | 案例 | 涵蓋 |
|---|---|---|
| `M2CorridorGameTests` | `native_drink_retains_effect_and_milk_returns_whole_cohort_windows` | 喝藥入場、喝牛奶整組返還 |
| `M2CorridorGameTests` | `native_cohort_walks_seam_splits_merges_and_returns_windows` | 走廊行走、跨接縫與返還 |
| `M5UniversePassageGameTests` | `passage_expires_after_one_of_two_crossed_and_the_chamber_opens_a_new_session_windows` | 原艙通道、到期、再出發 |

- 平台規則 [D-5]：3.1 的查詢為真就跑；Windows 或 Linux 上查詢為假就失敗；其他平台查詢為假才略過。所以它們在 Windows 與 Linux 上不可能走略過分支，XML 通過就代表真的跑過；macOS 上查詢為真也會跑（和 `M7RearmGameTests`、`M9PrepareTimeoutSupport` 的判斷一致）。
- 案例開頭先斷言 `PlayerCheckpointStore.unsupportedReason(server)` 為空，失敗訊息帶出原因，避免預檢不通過時卡到逾時才紅。
- `native_cohort_walks_seam_…` 的平台判斷寫在共用的 `cohortWalk`（`M2CorridorGameTests:854-855`）。helper 加一個參數，只打開 seam 這一案；south、east、west 三案維持略過。
- 方法名稱不改，避免動到 CI 下限與清單；`_windows` 結尾在這幾案只代表「需要原生 checkpoint」。
- 不選拉桿入場案 `native_lever_closed_buffed_cohort_enters_fixed_world_windows`：它結束時只關連線、沒有收尾，會留下活著的 session。
- 技術席讀碼確認這三案沒有用到 Windows 專屬的故障注入、junction 或 `WindowsCheckpointNative`。

### 5.4 維持原樣的案例

清單以 plan Step 0 對 `Platform.isWindows` 的 grep 為準（不只看 `_windows` 字尾），寫進 note。目前已知：
- `_windows` 結尾的方法 131 個，扣掉 5.3 的 3 個；
- `_windows` 結尾的 batch 219 個（M7 218 個、M4 1 個），M7 的照舊只在 Windows 註冊；
- 沒有 `_windows` 字尾、但 Linux 上也略過的：`M2CorridorGameTests:260`（`m9_corridor_pages_alloy_entrance_decorated`）、`:2286`、`:2389`、`:2431`、`:2467`（`m9_reject_*`）、`M6UniverseGameTests:43/48/366/387/407`。

理由：它們多半是故障注入或 Windows 專屬行為，入場核心由 5.3 與 5.2 涵蓋。

## 6. CI 與驗證政策

### 6.1 實作期間

- 照現行規則：開發分支採計 `windows-native`；Ubuntu `build` 照跑、不擋。[Q1]
- L1 之後，Ubuntu 的紅燈也要修。這是 controller 讀法 [D-7]：[Q1] 寫「從那之後 Linux 的失敗也要修」，但不修就不可能連續綠。
- Spark：每片 push 之後，在 Spark 上對同一個 SHA 分別跑 `./gradlew build`、`./gradlew runGameTest`、`./gradlew runGameTestM5`（各自一次呼叫，前一步失敗也照跑下一步，比照 CI 的 `!cancelled()`）。跑之前先確認可用記憶體足夠。連線方式與帳號只記在 controller 的本機記憶，不寫進 repo。
- Spark 沒涵蓋的：M6 與 legacy GameTest、M7 各段（含打開入場之後會真入場的 Main 段 spike 案與 Corridor 段 Rearm 案）。結案紀錄依 [Q6] 寫明 aarch64 沒驗到這些。

### 6.2 改成必要檢查的條件 [S4]

1. 從 L2 的第一個 commit 起算（L2 自己的 push 算第 1 次），連續 3 個改到程式或測試的 push，每個的 Ubuntu `build` 都在第一次執行就綠；
2. 其中最後一個 SHA 手動 dispatch 重型 CI，`m7-validation` 的 Ubuntu 綠；
3. 同一個 SHA 在 Spark 上的 `build`、`runGameTest`、`runGameTestM5` 都綠。

計數的細節（controller 讀法 [D-6]）：
- 「改到程式或測試」指改到 `src/`、`build.gradle`、`gradle.properties`、`settings.gradle`、`.github/workflows/` 或 `scripts/` 的 push。只改文件的 push 不算，也不打斷。
- 計數中的任何 SHA，Ubuntu `build`（含 dispatch 重型 CI 時同一個 SHA 再跑的那一次）紅了就歸零，從下一個 push 重新算。
- 12-16 以前（Linux 入場打開之前）的綠燈都不算。
- L2、L3 的程式 push 湊不滿 3 次時，不做人為的 commit，改成延後到之後自然出現的程式 push（例如 L4 的修正）。

三項都成立之後，向使用者報告證據，再改：
- `build.yml`：拿掉 `build` 的 `continue-on-error: true`（第 653 行）與 `m7-validation` 的 `continue-on-error: ${{ matrix.os == 'ubuntu-latest' }}`（第 30 行），並改寫跟著過時的註解（第 29、652 行）與步驟名稱（「非 Windows GameTest 平台契約」）；
- AGENTS：「專案基線」的驗證平台、「Tier 2」的 Ubuntu `build` 不採計、「milestone 合併 main 之前」的「Windows 各 job 綠燈」都改成含 Ubuntu；
- 測試分層 spec 文末加修訂（3.8）。

這不是新增 CI 段，只是改變既有 job 的判定。

### 6.3 Ubuntu 的步驟時限

Linux 入場打開之後，Ubuntu 的 GameTest 會多跑一些真入場的流程。Ubuntu 的 default、M5、「M6 與 legacy」三個步驟的上限都是 15 分鐘（Spark 上 M5 約 4.6 分鐘，Ubuntu CI 約 8 分鐘；技術席估計增加在分鐘以內，推論）。如果超過，先停下來問使用者，不自行放寬。

## 7. 切片

| 片 | 內容 | 風險與審查 |
|---|---|---|
| L1 | 3.1 判斷點、3.2 測試接縫、3.3～3.4 POSIX verifier、5.1 JUnit、5.2 改寫必紅斷言 | 高風險（checkpoint 是防吞物的核心），兩席審查 |
| L2 | 5.3 在 Linux 真跑的核心案例 | 一席審查 |
| L3 | 第 4 節字句與 README、3.8 的 spec 修訂、6.2 改成必要檢查（報告證據之後） | 一席審查 |
| L4 | Spark dedicated server 人工 smoke（含 HOME 回程；開始前先問使用者） | 一席審查（結果紀錄） |

合併 main、打 tag、刪除工作樹，結案時另問使用者。

## 8. 驗收

- **V1（Windows 不變）**：
  - Windows 本機 `.\gradlew.bat test` 全過，`PlayerCheckpointStoreTest`、`WindowsPlayerCheckpointVerifierTest` 全過；
  - 受影響的 GameTest 全過：default、M5，以及 M7 的 Main、Corridor、Entry、ExploreEntry 四段（含所有靠平台模擬造出 PLATFORM_UNSUPPORTED 的案例）；
  - CI `windows-native` 綠；合併 main 之前的重型 CI，Windows 各 job 綠。
- **V2（Linux x86_64，GitHub Ubuntu CI）**：
  - Ubuntu `build` 綠：JUnit XML 裡 `PosixPlayerCheckpointVerifierTest` 與 `PosixPlayerCheckpointStoreTest` 是執行（不是 skipped）；default、M5、M6 與 legacy GameTest 0 失敗；
  - 5.3 的 3 案在 XML 裡通過（它們在 Linux 不能略過，所以通過就是真的跑過）；
  - 重型 CI 的 `m7-validation` Ubuntu 綠。
- **V3（Linux aarch64，Spark）**：同一個 SHA 的 `build`、`runGameTest`、`runGameTestM5` 都綠，5.3 的案例通過。
- **V4（必要檢查）**：6.2 的條件成立並報告之後：
  - `build.yml` 的 diff 只有兩處 `continue-on-error`，以及跟著改的註解與步驟名稱；
  - 下一次 push 的 Ubuntu `build` 綠；
  - 手動 dispatch 一次重型 CI，`m7-validation` 的 Ubuntu 綠。
- **V5（人工 smoke，Spark）**[Q5][S6]：以 release JAR 開 dedicated server（`online-mode=false`、白名單 QC_A／QC_B、`server-ip` 綁區網位址），Windows 開發 client 連入：
  1. 入艙 → 走廊 → 喝牛奶整組返還 → 重啟伺服器 → 位置與物品正確；
  2. 塌縮到宇宙 → 從投影艙走 HOME 回到原艙 → 位置與物品正確。
  
  伺服器 log 裡 `quantumchamber` 的 WARN 與 ERROR 都沒有出現「checkpoint」（含「玩家原生 checkpoint 能力預檢未通過」）。
- **V6（macOS）**：只要求編譯，以及 POSIX 相關 JUnit 在 Linux 上通過；結案紀錄寫明 macOS 沒有實際執行。[Q3]
- **結案紀錄**：寫明 GitHub Ubuntu CI 驗的是 Linux／x86_64，Spark 驗的是 Linux／aarch64，以及兩邊各跑了什麼、沒跑什麼（6.1）。[Q6]

## 9. 已知限制

1. Linux／macOS 沒有祖先目錄的 HANDLE 鎖定：驗證途中如果 world 資料夾裡面的目錄被換成連結，不會被發現。[T]
2. Linux／macOS 的玩家檔沒有在驗證期間上鎖：檢查屬性到開檔之間被換成 FIFO，伺服器執行緒可能卡住；開檔之後被換掉再換回（ABA），路徑層級的再核看不出來。伺服器主機視為可信任的環境。
3. 存檔根以上的連結允許（[Q2]），所以 world 資料夾實際所在的位置由主機管理員決定。
4. 斷電：M2 spec 第 117 行本來就不保證跨檔原子與整機斷電。journal、catalog、ledger、discovery、`CandidateEntropyState`、收據檔寫入時只對暫存檔 `force`，rename 之後沒有對目錄 fsync。POSIX checkpoint 會 fsync playerdata 目錄，但不會 fsync `world/data`；ext4、xfs 通常會連帶寫下先前的 metadata，btrfs、ZFS 不保證，所以斷電後可能出現玩家檔比 journal 新（推論）。Windows 的 `ATOMIC_MOVE` 沒有 WRITE_THROUGH，也可能有同類窗口（推論）。
5. 檔案系統用類型清單判斷：清單外的遠端檔案系統不會被擋；清單外不支援 hardlink 的本機檔案系統也不會被擋，例如舊核心以 exfat-fuse 掛載的 exFAT（類型是 `fuseblk`），這時原艙可以出發，HOME 回程會一直以「紀錄寫不進去」被拒（推論）。
6. macOS 沒有任何實際執行的驗證。[Q3]
7. Linux／macOS 的單人遊戲（內建伺服器）沒有人工驗證；自動測試與 smoke 都是 dedicated server。
8. Linux 上的 HOME 回程沒有任何 GameTest（M7 所有需要入場的案例都在 `_windows` batch），只由 V5 的 smoke 驗一次。[S6]
9. 5.4 的案例在 Linux 上仍然略過，Linux 的故障注入路徑（寫入失敗、讀回失敗等）只有 Windows 驗過。兩個平台的差異在 checkpoint verifier 與 `HomeReceiptStore` 的平台分支；其餘 session 邏輯共用。
10. 效能（推論）：每位玩家的 checkpoint 都在伺服器執行緒上做一次檔案 fsync 與一次目錄 fsync。自動存檔剛寫完時，ext4 的 fsync 可能停頓到秒級；macOS 的 `F_FULLFSYNC` 每次可能數十毫秒。人數多的一組可能造成明顯卡頓。預檢每次出發嘗試都做目錄鏈的 metadata 檢查，目錄 fsync 只在每個程序第一次做（D-10）。L4 smoke 時觀察。

## 10. controller 的決定

- **D-1**：單一判斷點、三種結果。替代方案是在 `unsupportedReason` 與 `verifyAndForce` 各自判斷平台，但那樣測試接縫要攔兩處，也容易兩邊不一致。
- **D-2**：測試接縫改攔判斷點，理由見 3.2。這要改 testmod 的 `CheckpointPlatformFaultMixin`（不是 T4 檔）。
- **D-5**：5.3 的案例不改名；平台規則見 5.3。
- **D-6**：6.2 的計數細節。
- **D-7**：L1 之後 Ubuntu 的紅燈就要修（6.1）。
- **D-8**：技術席 I4 提的二選一（POSIX checkpoint 順便 fsync `world/data`，或列已知限制），選列已知限制。理由：M2 spec 第 117 行本來就不保證斷電；只多 fsync 一個目錄，其他寫入點（ledger、discovery、收據）的跨目錄落盤仍然不保證，加了也不能讓保證變完整。
- **D-10**：預檢的目錄 fsync 每個程序只做一次（3.3 目錄鏈第 6 步）。理由：被其他原因拒絕的艙，協調器每 20 tick 會重試出發，每次都 fsync 會變成每秒一次的磁碟同步；「這個檔案系統接受目錄 fsync」在同一個程序裡不會變。checkpoint 本身的目錄 fsync 每次都做。
- （v0.1 的 D-3、D-4、D-9 已分別由使用者裁示 [S3]、刪除（3.5）、使用者裁示 [S8] 取代。）

## 11. 使用者確認紀錄

第 11 節原本的 7 題，以及窄審之後補問的 2 題，都已在 2026-12-16 由使用者回答，原文在 Linux note 的「spec 裁示」節，結果見第 0 節的 [S1]～[S9]。

之後另問（不在這次）：L4 人工代操作的開始、合併 main、打 tag、刪除工作樹。

## 修訂（2026-12-23，1.4.0；使用者同意）

正文不動，以下取代對應字句。規則、驗收見 [1.4.0 設計](2026-12-22-release-1-4-0-design.md) 的 W6，裁示原文在 note `docs/implementation-notes/2026-12-22-release-1-4-0.md` 的「整合裁示」節。
- **5.3**：`cohortWalk` 四個方向都在 Linux 跑，平台參數已拿掉；拉桿入場案改成結束前先釋放 session，並在 Linux 跑。
- **5.4**：default、legacy、M5、M6、normal 的案例在 Linux 全部真跑，Ubuntu CI 也都有對應的步驟。M7 的 `EntryTrip` 段（17 案）也在兩個平台跑。只在 Windows 跑的剩下 M7 其他段的 `_windows` 案例。
- **已知限制第 9 項**：沒有 Linux 自動證據的只剩 M7 的 `_windows` 案例。
- Ubuntu 上傳發布用的 JAR 之前，先掃描有沒有混入測試碼；沒通過就不上傳。
