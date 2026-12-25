# M7 正規回程人工 smoke 清單

狀態：**已執行（2026-12-04，Claude 代操作，Ben 授權）。** 兩輪的結果見各表與文末「本輪實際操作」：H01～H07 與 client log 都是 PASS。執行後依 controller 處置（不是使用者裁示），H01 第 5 步與 H04 第 1 步「送回 B 的位置」的預期改成實測行為，原文保留在該步驟的括號內；文末「本輪實際操作」維持代操作員當時的紀錄。文中 note 與 README 的行號以本清單建立時的 `996e5d7` 為準。（建立時原文：「2026-12-04 依 T8 建立。由 Claude 代操作要先另獲使用者授權；沒有授權前只交出本清單，T8 保持未結（plan :412）。」）

範圍：H01～H07（規格 :344–:348、:540–:541；plan :414–:422、:582），加上 client log 檢查（plan :713）。預期照 T5、T6、T7 更正後的實際行為寫，不照舊稿；每一則預期後面括號是出處，找不到出處的寫「未確認，操作時觀察並記錄」。實際結果與預期不同時，保存截圖與 log 原件並回報，不自行改玩法（規格 :361）。

## 名詞與出處縮寫

- **原艙 A**：主世界（`minecraft:overworld`）裡自己蓋的量子艙，是回程的「家」。
- **投影艙 B**：從 A 出發、經量子通道到達平行宇宙之後，身後那座同位置的基岩艙。M7 起可以從 B 啟動回程。
- **宇宙 U**：B 所在的平行宇宙主世界，world key 形如 `quantumchamber:universe/<UUID>/overworld`（M6 人工清單 :11）。
- **回程走廊**：從 B 進入的走廊，只有一扇 **HOME 門**（回家的門）。
- **量子膜**：門口的膜。準備中不可穿過，通道開啟後可穿過；用比較器（開啟時 15）或實際走過去分辨（README :41）。
- 出處縮寫：「規格」＝[binding spec](../superpowers/specs/2026-11-13-m7-return-home-design.md)；「plan」＝[M7 plan](../superpowers/plans/2026-11-13-m7-return-home.md)；「note」＝[M7 實作紀錄](../implementation-notes/2026-11-13-m7-return-home.md)；「技術債表」＝ note「M7 已知限制與技術債」節（:156–:223）；「M6 清單」＝[M6 人工 smoke](2026-10-24-m6-manual-smoke.md)；「M5 規格」＝[M5 spec](../superpowers/specs/2026-10-01-m5-collapse-passage-design.md)；「README」＝[README](../archive/README-through-v1-7-0.md)；冒號加數字是行號；反引號內是 GameTest 案名。

## 總表

| 編號 | 內容 | 建議輪次（起草者建議，不是使用者裁示，執行前可改） | 結果（PASS／FAIL／未做） | 備註 |
| --- | --- | --- | --- | --- |
| H01 | 單人完整回程：A 探索 → B 啟動 → HOME 門 → 回 B → 過膜 → 回到 A；重登與重啟 | 輪次一（單人，開發 client） | PASS | A 門關著時的落點併在 H06 第 2 案做。子項 3、5、6 有備註：「正在檢查原艙…」這趟沒看到（H02-a 有看到）；送回 B 的點不是出發點；準備中的膜與比較器 11 看不到（同一秒就開通） |
| H02 | 原艙未載入、預先斷電、走廊內斷電、選門後斷電、選門後停用／拆除 | 輪次一（a～d）＋輪次二（e～g） | PASS | f 的選做（收尾後拆 A）未做；g 只驗了「藥效還在」那一支 |
| H03 | dedicated 兩人一跨一留、另一端被告知忙碌、到期不拉回 | 輪次二 | PASS | 第 3 步的「未確認」實測結果：收尾後 A 會立刻自動出發（P1 在艙內、有藥效、門關著）。P2 的關閉提示前兩次沒截到，重做兩次後截到 |
| H04 | 牛奶／藥效到期回 B、兩個世界身分、兩端各一次 `/reload`、走廊死亡 | 輪次一 | PASS | 第 4 步（選做）在輪次一沒喝下去，改在輪次二補做並通過；第 5 步的選做（檢查中 `/reload`）未做；第 7 步看不出中間是否先到主世界出生點，server 有一則帶 stack trace 的 WARN |
| H05 | release JAR、不含 testmod 的伺服器實跑回程，真 client 看門、牆、膜與標題 | 輪次二 | PASS | client 用開發 client（同 HEAD）；回程的準備中（sealed）膜沒截到，因為同一 tick 就開通 |
| H06 | 三種情況都要親手開關一次門才再出發 | 輪次一（第 1、3 案）＋輪次二（第 2 案） | PASS | 第 1 案第一次操作有誤，重做；第 3 案實際落在通道期間 |
| H07 | 回程期間外人按 B 門被拒；參與者在準備期間關門取消回程 | 輪次二 | PASS | 第 3 步實際落在通道期間（比較器 15），準備期間抓不到 |
| log | 進回程走廊時 client log 沒有 `Missing model`／`Unable to load model` | 輪次一、二都查 | PASS | 兩輪各 0 筆 |

輪次一：單人，開發 client（`runClient`）。輪次二：dedicated 伺服器兩位玩家，建議直接用 release JAR 開服，同時滿足 H05。H06、H07 與 H01～H05 同一輪執行（plan :582）。任何一列 FAIL 或未做，T8 不結案（plan :412、:443）。

## 開始前

### 環境

1. 程式基準：T7 結案的最終 code pin `c1bcd9b`。執行當下的 HEAD 與它之間只能有文件變更，在工作樹執行 `git -c safe.directory="<工作樹路徑>" -C "<工作樹路徑>" diff --stat c1bcd9b HEAD -- src scripts .github build.gradle gradle.properties` 應該沒有輸出；有輸出就先停下回報（note :152）。記下 HEAD 全 SHA。
2. 版本：Minecraft 1.21、Java 21、Fabric Loader 0.17.2、Fabric API 0.102.0+1.21（AGENTS「固定技術基線」）。
3. release JAR：在工作樹執行 `.\gradlew.bat remapJar`，取 `build/libs/` 下**不帶** `-sources` 的 JAR，記 SHA-256（`Get-FileHash`）。
4. 開發 client：`.\gradlew.bat runClient`，目錄是 `run/client-base`，不帶 testmod（M6 清單 :32）。
5. 開發 dedicated：`.\gradlew.bat runServer`，目錄是 `run/server`。啟動前先看 `run/server/server.properties` 的 `level-name`，不要開到 `m1-smoke` 或任何既有世界（README :94）。
6. release dedicated（輪次二）：放在 repo 外的資料夾，內容只有 Minecraft 1.21 伺服器、Fabric Loader 0.17.2（M6 用 Fabric 官方 server launcher 1.1.2，M6 清單 :19；下載要使用者授權，M6 清單 :33）、Fabric API 0.102.0+1.21 與上面的 release JAR，`mods` 裡不能有 testmod。
7. **client 與 server 必須同版**：兩端都用同一個 HEAD 建出的程式。M7 讓量子艙門多了一個方塊狀態屬性，狀態數由 10 變 20（note :1332；plan :714），版本不同時方塊狀態對不上。混用的實際症狀未確認，本清單不做。client 可用開發 client（M6 做法，M6 清單 :19），或在官方啟動器裝同一個 release JAR；用哪一種要記錄。
8. 玩家資料要在本機 NTFS 磁碟（工作樹所在的 C: 即可）；不符時入場會被拒、比較器停在 7，log 有 WARN（README :59）。

### 世界

1. 只用新建的專用測試世界，例如單人 `run/client-base/saves/QC-M7-SP-<日期>`、多人 `QC-M7-MP`；不開使用者世界與既有證據世界（AGENTS「檔案與測試安全」；README :94）。
2. 第一次回程寫入後，存檔的 session journal 會升到 schema 6，舊版無法讀取。開第一趟回程前，先把整個世界複製到 repo 外備份，之後也一併保留 `data/quantumchamber_home_receipts/`（README :33）。搬移或還原世界前照 AGENTS「檔案與測試安全」核對：路徑正確、不是 junction 等 reparse point、沒有 Java 在用、`session.lock` 已釋放。
3. 佈置（記為受控佈置，比照 M6 清單 :35）：創造模式加指令；可停日夜、停天氣、不生怪；H04 的走廊死亡要把 `keepInventory` 關掉、`doImmediateRespawn` 關掉。藥效可用 `/effect give @s quantumchamber:quantum_state <秒數>` 調長或調短。
4. 原艙 A：蓋在主世界、離世界出生點遠一點（例如數百格），讓你人在宇宙 U 時 A 所在區塊不會一直載入（H02 的 a 案要用）。用紅石方塊供電（之後方便移除）；在 Controller 旁放比較器讀狀態；A 艙內放一個裝了已知物品的箱子並截圖（H01）。

### 證據

1. 證據資料夾放 repo 外，例如 `C:\Users\Ben\Documents\QC-acceptance-evidence\<日期>-m7\`，內含 `notes.md`、截圖、各 log 複本、收據目錄清單與 `evidence-index.json`（每個檔的 SHA-256）（比照 M6 清單 :44）。
2. 每一列記：時間、操作者、HEAD、JAR SHA-256、世界名、玩家名、實際按鍵與畫面、兩端狀態（比較器讀值）、玩家位置（`/data get entity @s Dimension`、`/data get entity @s Pos` 或 F3），以及 log 路徑（plan :412；M6 清單 :7）。
3. log 位置：開發 client `run/client-base/logs/latest.log`；開發 dedicated `run/server/logs/latest.log`；release 伺服器與啟動器 client 各自的 `logs/latest.log`。跨過本機午夜時 log 會輪替成 `<日期>-<n>.log.gz`，要一起看。
4. 回程收據：每一趟回程收尾後，世界的 `data/quantumchamber_home_receipts/` 會多一個 `<旅程識別碼>.dat`（規格 :165）。每趟前後用 `Get-ChildItem` 與 `Get-FileHash` 記錄。

### 先讀：會影響判讀的已知行為

1. **關門要點 Controller**：門開著時門格沒有外框、點不到，要從艙內點 Controller 關門（M6 清單 :42）。**用 Controller 關門時，回程的在地提示（例如「這座艙已有旅程進行中」「無法確認這座投影艙的原艙，不能回程。」）會被 Controller 自己的狀態字句蓋掉**（技術債表 :216）。門被拒、沒有變化的操作不會被蓋。看不到這兩句不直接算 FAIL，判定以門有沒有變化、有沒有出發、比較器讀值為準。
2. **親手開關一次才再出發**：參與者在準備或通道期間關門結束旅程、回家到 A、B 的回程收尾之後，就算艙有電、門關著、全員有藥效也不會自動出發，比較器停在 3；要玩家親手把門打開、再關上一次才出發。系統代關的門、指令改方塊、斷電再供電、停用再啟用、重啟、`/reload` 都不算（規格 :424–:432；README :43）。還沒選門就被系統整組送回艙內（牛奶、藥效到期、隊友斷線等）**不**上這個鎖，條件仍齊時可能立刻再出發；「會立刻再出發」是推論，未實測（規格 :522）。
3. **B 啟動被拒之後不會自動重試**：原艙沒電、停用、檢查逾時或 `/reload` 讓 B 這次啟動失敗之後，就算原艙修好，也要在 B 親手開關一次門（或 B 斷電再供電）才會重新檢查（note :72、:82；`entry_start_check_rejection_waits_for_reclose`）。B 在「正在檢查原艙…」期間斷電又很快恢復，B 可能停在比較器 3，同樣要親手開關一次門（技術債表 :214）。
4. **寫出失敗要等下次存檔**：Windows 偶發的檔案寫入被拒（AccessDenied）時，點 HOME 門會看到「回程選擇沒有完成，請稍後再點一次門。」，仍未選定，log 有 WARN（note :75；WARN 固定寫「寫出未確認」，被拒時也這樣寫，技術債表 :219）。之後整台伺服器的回程提交與入場可能被擋住，要等下一次存檔（自動存檔或 `/save-all`）或伺服器的退避重試把它收斂（技術債表 :213；規格 :401–:403）。遇到時保存 log 原件並回報。
5. 停服時正在「正在檢查原艙…」的玩家也會收到「原艙檢查逾時，請稍後重試」（技術債表 :217）。「新走廊還在生成，請稍後再點一次。」的觸發條件比實際需要寬（技術債表 :218），看到就等一下再點。
6. **不要強制結束遊戲或伺服器**：跨膜已確認但玩家資料還沒存下時崩潰，重登可能仍在 B（規格 :304）；重新出發的鎖與 B 的重試記號在區塊存檔前崩潰會遺失（規格 :433；技術債表 :215）。本清單只做正常存檔退出與正常停服。
7. 投影艙 B 裡的容器是空的（投影會清空容器）；到達 A 時不調整高度、不找安全落點；準備階段沒有等待上限，也沒有狀態提示（規格 :215、:361、:520–:521）。
8. 回程到 A 的那一刻也是「親手開關一次」的上鎖點：之後要從 A 再出發，一樣要親手開關一次門（規格 :427）。

---

## H01 單人完整回程

**要做什麼**：單人從 A 探索到宇宙 U，從投影艙 B 正常啟動回程，經唯一的 HOME 門回 B、過膜，回到 A 的同一個位置；再重登、重啟確認仍在 A（規格 :344；plan :414）。

1. 在 A 喝量子態藥水、進艙、關門 → 在一般走廊點一扇「新宇宙」門 → 依 M5 回到 A 艙內，門口量子膜開通後走過去。
   預期：到達宇宙 U，畫面中央顯示「你已進入新的宇宙。」（選既有宇宙則是「你已進入另一個宇宙。」），身後是同位置的基岩投影艙 B（README :41）。用 `/data get entity @s Dimension` 記下 U 的 world key。
2. 在 B 的 Controller 旁放紅石方塊供電，人站在艙外。
   預期：B 的比較器是 3（已確認是本艙的合法投影、閒置）；如果是 0，表示 B 沒被認出，不能回程（規格 :190；note :72）。
3. 全員帶著未到期的藥效（不夠就補喝）完整進入 B，點 B 的 Controller 關門。
   預期：A 未載入時先在畫面下方看到「正在檢查原艙…」，不久後進入回程走廊；檢查中的 B 比較器是 7，走廊期間是 11（規格 :83；`entry_start_messages_follow_root_status`；`door_close_tells_chamber_busy_only_when_other_end_busy`；note :72）。A 若在 10 秒內載入不了，會看到「原艙檢查逾時，請稍後重試」，照先讀第 3 點重試（規格 :198）。
4. 在走廊回頭、往左右走，走到換頁之後再回來。
   預期：整條走廊只有一扇 HOME 門，門板中央是**青色**（一般艙門是紫色面板），在入口站之後的下一個門位、固定一側；原本會出現側門的其他位置都是牆，往左右走或換頁都不會出現第二扇；入口的正面門在走廊內保持關閉（規格 :94–:96；note :1333；README :27、:61）。HOME 門實際在左側或右側，記錄下來。
5. 點 HOME 門。
   預期：A 未載入時先看到「正在檢查原艙…」；之後**立刻開始回程**，全員被送回 B 艙內，依整組的出發位置排序分配艙內地板格（從靠門那一排起；單人時每次同一格，不一定是出發時站的那一格），朝向沿用出發時的朝向（2026-12-04 依實測與 `ChamberReturnPlacement` 更正；原文「全員被送回 B 艙內出發時的位置」），不會停在走廊等待（note :645；規格 :207；`select_check_messages_follow_root_status_and_building_hint`）。看到「新走廊還在生成，請稍後再點一次。」就等一下再點（技術債表 :218）。
6. 在 B 艙內等。
   預期：門口先是不可穿過的量子膜（準備中，比較器 11），之後變成可穿過（比較器 15）；通道開啟約 60 秒（規格 :152、:190、:211；README :41）。開通當下有沒有聊天列或畫面提示：規格 §11 的必要訊息不含這一句，未確認，操作時觀察並記錄。**通道開啟後不要點 B 的門或 Controller**，參與者這樣做會結束回程（規格 :464；M5 規格 :658）。
7. 走過量子膜。開始前與到達後各看一次 F3 座標與朝向。
   預期：到 A 的同一個 XYZ 與朝向（只差一步的移動量），畫面中央顯示「已回到原本世界。」；`Dimension` 是 `minecraft:overworld`；已到 A 的人不會再收到「量子通道已關閉。」（規格 :215、:221；`home_arrival_requires_player_reclose_at_a`；`home_arrival_title_and_closed_notice_skip_arrived`）。
8. 打開 A 艙內的箱子。
   預期：物品與出發前截圖相同；回程不會寫入、清空或修復 A 的方塊與容器（規格 :48、:212；`home_arrival_requires_player_reclose_at_a` 的 `ARRIVAL_WROTE_ROOT`）。
9. 看世界資料夾的 `data/quantumchamber_home_receipts/`。
   預期：多一個 `.dat`（規格 :165）。
10. 正常存檔退出到標題畫面再進入；再把遊戲完全關掉重開、進同一個世界。
    預期：兩次都在 A、同一個位置（規格 :305）。

| 子項 | 結果 | 備註／證據 |
| --- | --- | --- |
| 1 到達 U、B 在身後 | PASS | 16:32:13 跨越，標題「你已進入新的宇宙。」（`163215-QC_A-arrival-U-title.png`）；U 是 `quantumchamber:universe/78f1d6b0-2329-8970-a719-7e26ec520828/overworld`（NEW）；身後是 InstanceKind=PROJECTION 的 B |
| 2 B 比較器 3 | PASS | 放紅石方塊前 0，放後 3（`/data get block 403 126 399 OutputSignal`），ChamberState IDLE |
| 3 檢查提示、進回程走廊 | PASS | 16:36:31 用 Controller 關 B 門，同一秒 HOME ARMING、進走廊；走廊中 B 比較器 11。這趟畫面只看到 Controller 字句「條件已齊，等待啟動。」，沒看到「正在檢查原艙…」，比較器 7 也來不及讀（同一秒就進走廊）。H02-a 那趟有看到「正在檢查原艙…」 |
| 4 唯一青色 HOME 門、其他是牆 | PASS | HOME 門和入口門在同一面牆（北牆），在入口往西的下一個門位；面向入口門時在左手邊，往西走時在右手邊。門板中央青色，F3 顯示 home_marker=true。往東走換頁（x 997→2449）再走回、往西走 15 格，其他門位都是牆（`163835`～`163906-QC_A-home-*.png`） |
| 5 選門後立刻回 B | PASS | 16:40:16 點 HOME，同一秒送回 B，沒有停在走廊；點門後沒看到「正在檢查原艙…」（畫面在換維度的載入中）。備註：清單寫「送回 B 艙內出發時的位置」，實際送回 (405.5,121,401.5)，朝向是出發時的 (-180,-59.387)；出發點是 (403.5,121,402.5)。在 B 艙內，但不是出發的那一格；本輪其他幾趟送回 B 也都是艙內門邊的固定點（QC_A (405.5,401.5)、QC_B (404.5,401.5)） |
| 6 膜由不可穿過變可穿過、比較器 15 | PASS | 可穿過的膜與比較器 15 已確認（16:40:28 讀 15；`164035-QC_A-B-membrane-before-cross.png` F3：membrane=passable_x）。log 中 PREPARE、套 sealed 膜、PASSAGE_READY 都在 16:40:16 同一秒，不可穿過的膜與比較器 11 來不及看到。開通當下聊天列沒有提示；動作列在截圖中沒看到（畫面下方有一部分被指令輸出遮住） |
| 7 同座標回到 A、標題 | PASS | 16:40:35 log「傳送到原艙 A 的同 XYZ、yaw、pitch 與速度」(405.069,121,400.321) yaw 159.9；Dimension `minecraft:overworld`；標題「已回到原本世界。」（`164036-QC_A-home-arrival-1.png`）；全員已跨（ALL_CROSSED），沒有「量子通道已關閉。」 |
| 8 A 箱子內容不變 | PASS | 出發前、回家後都是鑽石 3、蘋果 5、命名牌 1（`162755-QC_A-chestA-before.png`、`/data get block 405 121 405 Items`） |
| 9 收據多一個 | PASS | 本來沒有這個目錄，回家後多出 `f4379c13-fdef-45e0-af18-97922eea9b57.dat`（952 bytes，SHA-256 1551087E…4CCF） |
| 10 重登、重啟仍在 A | PASS | 16:41 存檔退出再進入、16:42～16:43 完全關掉遊戲重開，兩次都在 `minecraft:overworld` (403.5,121,403.5)，就是退出前的位置 |
| A 門關著時的落點（見 H06 第 2 案） | PASS（觀察） | 輪次二 17:16:42：落點是關著的 A 門格內 (405.131,121,400.300)，約 1 秒後玩家在 (405.131,121,401.415)（被推進艙內約 1.1 格）；生存模式，生命值 20/20、無傷；系統沒有開門；畫面是艙內面向關著的門，有標題 |

## H02 原艙狀態的各種情況

**要做什麼**：原艙未載入、預先斷電、在走廊裡斷電、選門後斷電、選門後停用或拆除，各看一次行為（規格 :345；plan :416）。

切斷 A 的供電有兩種做法，擇一並記錄：(1) 第二位玩家在 A 拆掉供電的紅石方塊；(2) 單人用指令 `/execute in minecraft:overworld run forceload add <x> <z>` 後 `/execute in minecraft:overworld run setblock <x> <y> <z> air` 拆掉供電方塊，再 `forceload remove`（只動艙外的供電方塊，屬受控佈置；單人指令做法未實測）。強制載入會讓 A 一直載入，所以 a 案要最先做。

- **a. 原艙未載入時檢查成功**（單人）：就是 H01 第 3、5 步。預期：看到「正在檢查原艙…」後照常進走廊、照常選門（規格 :83；`entry_start_messages_follow_root_status`）。A 如果離出生點太近而一直載入，可能看不到這句，記錄實際情況。
- **b. 出發前 A 已斷電**（單人）：人在 B 艙外時先切斷 A 的供電，再照 H01 第 3 步關 B 的門。預期：顯示「原艙沒有供電，無法回程。」；不進走廊、藥效不扣、人不移動（規格 :83、:258；`entry_start_messages_follow_root_status`）。恢復 A 供電之後 B 不會自己重試，要在 B 親手開關一次門才會重新檢查並進走廊（先讀第 3 點）。
- **c. 走廊裡 A 斷電**（單人）：進回程走廊後切斷 A 的供電，再點 HOME 門。預期：A 斷電不會讓這趟取消；點門時顯示「原艙沒有供電，無法回程。」，HOME 門不開、沒有選定，仍留在走廊（規格 :72、:99、:258；`select_check_messages_follow_root_status_and_building_hint`）。恢復 A 供電後再點一次，照常選定並回 B。
- **d. 選門之後 A 斷電**（單人）：點 HOME 門、被送回 B 之後立刻切斷 A 的供電。預期：照常準備、膜開通、過膜回到 A；A 在這趟收尾前仍受保護（規格 :50、:259；`root_stop_unlocks_only_after_checkpoint`；`home_crossing_four_facings_with_root_unpowered`）。
- **e. 選門之後管理員停用 A**（輪次二，需要第二位玩家在 A）：P1 從 B 回程、選門、膜開通（比較器 15）之後、還沒過膜前，P2 在 A 雙手空手蹲下右鍵 A 的 Controller 切成停用。預期：
  - P2 看到「原始艙體已登記停用；回程停止仍在收尾中。」或「原始艙體已停用；…」其中一句，哪一句未確認，記錄實際字句（規格 :245）；
  - 還沒過膜的 P1 收到「回程已停止，回家的選擇已保留。」，之後不會再被送去 A，留在 B（規格 :260、:267–:268；`root_stop_sends_return_stopped_to_not_crossed`）；
  - 收尾完成後 B 的門變成一般開門，A 解除占用；舊旅程的收據檔保留不變（規格 :260、:290；`root_stop_unlocks_only_after_checkpoint`）。
- **f. 旅程中嘗試拆 A**（輪次二；建議在 e 案停用之前、旅程進行中做）：P2 以生存模式與創造模式各攻擊一次 A 的 Controller。預期：都拆不掉，收尾完成前 A 維持保護（規格 :50；V05 :331；`entry_comparator_follows_local_stage_and_a_stays_protected` 的普通玩家拆 A 被拒）。規格只寫一般玩家被拒，創造模式也被擋是依「收尾前維持保護」的推論，未確認；提示字句也未確認，都記錄實際結果。拆除本身讓旅程停止的情況，一般操作做不到（旅程中 A 受保護），自動測試也沒有案（技術債表 :200），做不到就記「未做」並寫原因。（選做，放最後做，因為會毀掉 A：收尾後把 A 斷電到比較器 0、以創造模式拆掉 Controller，再到 B 關門。預期：拆除會清掉 A 的紀錄（README :57），B 因此認不出原艙：比較器 0，不啟動；提示「無法確認這座投影艙的原艙，不能回程。」可能被 Controller 字句蓋掉（`entry_start_messages_follow_root_status` 第 5 項以暫時移除 A 的紀錄代表；技術債表 :216）。實際拆除後的行為以操作結果為準。）
- **g. 修好 A 不會復活舊旅程；沿用藥效開新旅程**（輪次二）：e 案之後 P2 再把 A 切回啟用。預期：舊旅程不會自己續行、沒有人被移動（規格 :155、:306）；收尾還沒完成時啟用會被擋下並看到「原始艙體仍有回程在收尾，暫時不能啟用。」（規格 :247）。接著 P1 在 B 艙內（門是開的）親手關門。預期：藥效還在就直接開始新的回程（先檢查原艙、進新的走廊），不必先出艙；藥效已過期則要補喝才會出發（規格 :289–:291；`root_stop_unlocks_only_after_checkpoint` 的 `NEW_SID_NOT_FRESH`、`REFILL_NOT_STARTED`）。

| 子項 | 結果 | 備註／證據 |
| --- | --- | --- |
| a 未載入檢查成功 | PASS | 16:54:23（U2 的 B）：A 先前用 forceload 載入、移除 forceload 約 70 秒後關 B 門，畫面下方「正在檢查原艙…」（`165423-QC_A-h02a-1.png`），之後照常進走廊、照常選門。H01 那一趟沒看到這句（見 H01 子項 3） |
| b 出發前斷電被拒、修好後要親手開關門 | PASS | 斷電做法 (2)：`/execute in minecraft:overworld run forceload add 403 400` 後 `setblock 403 127 400 air`，A 比較器 0。16:52:33 關 B 門 → 動作列「原艙沒有供電，無法回程。」（`165233-QC_A-h02b-1.png`，沒被 Controller 字句蓋掉），log「HOME 入場的原艙檢查未通過（LOW），拒絕啟動」；人沒移動、藥效還在、B 比較器 3。恢復 A 供電後等 8 秒以上不自動重試；親手開、關一次 B 門才重新檢查並進走廊 |
| c 走廊裡斷電鎖住 HOME 門 | PASS | 16:59 進走廊後切 A 供電（A 比較器 11，旅程沒取消）；點 HOME → 「原艙沒有供電，無法回程。」（`165925-QC_A-h02c-1.png`，部分被聊天列遮住），門沒開、沒選定、仍在走廊。恢復供電後再點，17:01:00 選定並回 B |
| d 選門後斷電仍回到 A | PASS | 17:02:26 選定回 B 後切 A 供電（A 比較器 11）；通道照常開通（B 15），17:02:58 過膜回到 A |
| e 選門後停用：停止、留在 B、B 門一般開門、解除占用 | PASS | 17:30:26 P1 選定、B 15；P2 在 A 艙外空手蹲下右鍵 Controller：P2 看到「原始艙體已停用；仍供電或返還中會保留保護，斷電返還完成後可拆改。」（實際是這一句，`173058-QC_B-h02e-disable-B 0.75.png`）；同一 tick log「ROOT_DISABLED … 本趟停止旅行、保留選擇」並收尾、B 門一般開門；P1 畫面「回程已停止，回家的選擇已保留。」（`173100-QC_A-h02e-A-msg.png`），人留在 B；收據 `fa266fd4-….dat` 保留；A 比較器 0（停用中） |
| f 旅程中拆 A 被拒 | PASS | 在 e 之前、通道開著時：P2 生存模式左鍵按住 2.5 秒 → 「無法拆除：請先斷電完成返還，再使用創造模式。」；創造模式左鍵 → 「請先斷電並等待載入協調與返還完成。」；兩次 Controller 都還在（`173032`、`173038-QC_B-h02f-*.png`），A 比較器 11；伺服器 WARN「Mismatch in destroy block pos」（原版拒絕破壞時的訊息）。選做（收尾後斷電拆 A）未做：會毀掉 A，且時間優先給必做項 |
| g 修好不復活、沿用藥效開新旅程 | PASS（部分） | 17:31:47 P2 再次蹲下右鍵 → 「原始艙體已啟用；供電後補齊關門、玩家與藥水條件即可啟動。」（收尾在 e 的同一 tick 已完成，所以沒出現「仍有回程在收尾」），A 比較器 3；舊旅程沒有續行，P1 仍在 B。17:32:52 P1 在 B 艙內（門開著、藥效還在）親手關門 → 17:32:53 直接開始新回程（進走廊）。「藥效已過期要補喝」那一支沒測 |

## H03 dedicated 兩人一跨一留

**要做什麼**：dedicated 伺服器上兩人一起回程，一人過膜、一人留下；另一端在旅程中被告知忙碌；到期後不把已過膜的人拉回（規格 :346；plan :418）。

1. P1、P2 一起從 A 探索到 U，都在 B 艙內、帶藥效，關門進回程走廊；其中一人點 HOME 門。
   預期：兩人一起被送回 B，膜開通後 B 比較器 15（規格 :190、:207）。
2. P1 過膜，P2 留在 B 艙內不過膜。
   預期：P1 到 A 同座標並看到「已回到原本世界。」；P2 沒有任何提示（規格 :221；`two_players_one_crosses_one_stays_riding_and_outsiders_never_cross`）。
3. 通道還開著時，P1 在 A 艙內親手開門、再從 Controller 關門。
   預期：A 不會開始新的旅程，A 比較器 11；應送出「這座艙已有旅程進行中」，但會被 Controller 字句蓋掉，看不到不算 FAIL（規格 :190、:465；`door_close_tells_chamber_busy_only_when_other_end_busy`；技術債表 :216）。注意：這次親手關門可能已解除 A「要親手開關一次」的鎖，旅程收尾後若 P1 仍在 A 艙內、帶藥效、門關著，A 會不會自動出發未確認，操作時觀察並記錄；不想被帶走就先喝牛奶或把門打開。
4. 等到通道約 60 秒到期。
   預期：P2 收到「量子通道已關閉。」，留在 B；P1 不會被拉回，留在 A、沒有提示；B 的門變成一般開門；收據多一個（規格 :221、:279；`partial_crossing_preserves_deadline`；`home_arrival_title_and_closed_notice_skip_arrived`）。之後 B 比較器 3，P2 要親手關一次門才會再出發（先讀第 2 點）。

| 子項 | 結果 | 備註／證據 |
| --- | --- | --- |
| 1 兩人回 B、比較器 15 | PASS | 佈置：P1、P2 從 A 出發時 P1 跨到 Ux（`quantumchamber:universe/067889f6-…/overworld`），之後兩人用 `/execute in <Ux> run tp` 放進 B（受控佈置）。17:19:19 HOME ARMING participants=2；17:19:46 P1 點 HOME，兩人都回 B（P2 在 (404.5,121,401.5)），B 比較器 15 |
| 2 一跨一留、只有過膜者有標題 | PASS | 17:19:57 P1 過膜回 A、有標題；P2 的聊天列沒有任何訊息。P2 的動作列在 P1 跨越當下沒有另外截圖 |
| 3 另一端忙碌，A 不出發、比較器 11 | PASS | 17:20:12～17:20:23 P1 在 A 艙內親手開門、再從 Controller 關門：A 沒出發、比較器 11；動作列是 Controller 字句「艙體已進入量子準備、活動或安全返還狀態。」，看不到「這座艙已有旅程進行中」（已知會被蓋掉）。**「未確認」項目的實測結果**：17:20:47 回程到期收尾後，17:20:48 A 立刻自動出發（session 337d7b75，P1 在艙內、有藥效、門關著；17:20:23 的親手關門已把 A latch 清成 0b）。P1 之後喝牛奶回 A |
| 4 到期：留下者收到關閉提示、已過膜者不拉回 | PASS | 17:20:47 EXPIRED：B 門一般開門、收據多 `eba9ad7f-….dat`、P1 沒被拉回；之後 B 比較器 3（A 有旅程時讀 11），B latch 1b。P2 的「量子通道已關閉。」第一次截圖太晚沒截到，17:37～17:41 照同樣步驟重做兩次：到期時 P2 畫面有「量子通道已關閉。」，同一秒截的 P1 畫面沒有提示（`174100-QC_A-h03-4-A-at-expiry.png`、`174101-QC_B-h03-4-B-at-expiry.png`） |

## H04 回 B、兩個世界身分、`/reload`

**要做什麼**：還沒選門時喝牛奶或藥效到期會整組回 B；記錄 B 與 A 是不同世界；B 與 A 各做一次 `/reload` 後都能開新旅程（規格 :347；plan :420）。另外照 T5 更正的實際行為觀察走廊死亡。

1. 從 B 進回程走廊（不點 HOME 門），喝牛奶。
   預期：整組回到 B 艙內，依整組的出發位置排序分配艙內地板格（從靠門那一排起；單人時每次同一格），朝向沿用出發時的朝向（2026-12-04 依 H01 第 5 步的實測更正，本步實測落點 (405.5,121,401.5) 與 H01 相同；原文「整組回到 B 艙內出發時的位置」）；藥效不退回；不上「親手開關一次」的鎖（規格 :46、:522；README :21；`milk_or_buff_lapse_returns_whole_cohort_to_b_without_refund`）。
2. 在 B 艙內執行 `/data get entity @s Dimension` 與 `/data get entity @s Pos`；回到 A 後再記一次。
   預期：B 是 `quantumchamber:universe/<UUID>/overworld`，A 是 `minecraft:overworld`，兩艙的 Controller 座標與朝向相同（規格 :135；M6 清單 :11）。
3. 先喝牛奶清掉原本的藥效，再用 `/effect give @s quantumchamber:quantum_state 20` 給 20 秒藥效，從 B 進走廊，等它到期。
   預期：同第 1 步，整組回 B（同一個 GameTest）。
4. （選做）選門之後喝牛奶。預期：不會取消回程（規格 :47）。
5. 在 B 執行 `/reload`，之後在 B 帶藥效親手開關一次門。
   預期：照常檢查原艙、進入新的回程走廊（`formal_a_and_b_reload_independently`）。選做：在「正在檢查原艙…」期間 `/reload`，預期出現「原艙檢查逾時，請稍後重試」，要再親手開關一次門才重新檢查（規格 :312；`entry_start_check_timeout_and_reload_wait_for_retrigger`）；時機不好抓，抓不到就記「未做」。
6. 回到 A 之後執行 `/reload`，再從 A 做一次一般探索（A 剛回家，要親手開關一次門才出發）。
   預期：走廊有一般的候選門，可以照常選門、塌縮、過膜（規格 :334；`formal_a_and_b_reload_independently`）。若 log 出現 M6 的設定 lifecycle WARN（開頭是「M6 設定 context 已停用到重啟」等），記錄下來（M6 清單 :20）。
7. 走廊死亡（T5 更正的實際行為）：`keepInventory` 關掉、身上帶幾樣物品，從 B 進走廊（不點 HOME 門）後執行 `/kill @s`，在死亡畫面停幾秒再按重生。不要先設床。
   預期：走廊掉落的物品被送回 B 艙內；按重生之後先出現在主世界 `minecraft:overworld` 的出生點附近，接著被送回 B；停在死亡畫面時艙一直被占用，按重生後才送回並釋放（note :1059；`corridor_death_returns_to_exact_b_with_returned`）。設了床時的落點沒有驗過，未確認。

| 子項 | 結果 | 備註／證據 |
| --- | --- | --- |
| 1 牛奶整組回 B | PASS | 16:54:54 走廊喝牛奶 → log「整組返回 B（正常結束，非故障、不退款）」；回到 B (405.5,121,401.5)；效果全清（沒退回藥效）；B latch 0b。之後 16:55:17 門關著時給藥效，16:55:18 立刻再出發，印證「沒選門被送回不上鎖、條件齊會立刻再出發」 |
| 2 兩個世界身分、同座標 | PASS | B：`quantumchamber:universe/5795ff48-6faa-822e-8740-fce219b628c5/overworld`（H01 的 U1 是 `…/78f1d6b0-…/overworld`）；A：`minecraft:overworld`；兩艙 Controller 都在 (403,126,400)、facing=north（`/execute if block … [facing=north]` 兩端都成立） |
| 3 藥效到期整組回 B | PASS | `/effect give … 20` 後立刻進走廊（16:55:18），16:55:37 到期整組返回 B |
| 4 選門後牛奶不取消（選做） | PASS | 輪次一 17:02 試一次，牛奶沒喝下去（效果仍在，原因未查）。輪次二 17:34 選門回 B 後由 P2 喝牛奶：效果清空、B 比較器仍 15、回程沒取消，P1 照常過膜 |
| 5 B `/reload` 後開新旅程 | PASS | 16:55:58 B `/reload`（「重新載入中！」）→ 親手開門、給藥效、親手關門 → 16:56:12 進新的回程走廊。選做（檢查中 `/reload`）未做 |
| 6 A `/reload` 後一般探索正常 | PASS | 17:04:28 A `/reload` → 親手關 A 門 → 一般走廊有候選門 → 選門 → UNIVERSE d06b02bd → 17:04:59 過膜。log 沒有 M6 設定 lifecycle WARN |
| 7 走廊死亡：物品回 B、先到主世界出生點再回 B | PASS（部分） | keepInventory=false、doImmediateRespawn=false、未設床，帶鵝卵石 5、鐵錠 3。16:57:08 `/kill` → server WARN「HOME 入場交易保留 RETURNING（返回 B）」並附 `IllegalStateException: 活動中的 B 身分或完整 cohort 效果失效` stack trace；停在死亡畫面約 30 秒；16:57:40 按重生 → 「正在載入地形…」→ 0.6 秒內已在 B (405.5,121,401.5)，log 同一秒「整組返回 B 完成，解除占用」；物品都在 B 艙內 (403.5,121,403.5)。中間是否先出現在主世界出生點，畫面（只有載入畫面）與 log 都看不出來。死亡期間艙是否占用沒讀到（死亡畫面不能下指令），只能由「按重生後才解除占用」推得 |

## H05 release JAR 實跑與外觀

**要做什麼**：伺服器只裝 release JAR（不含 testmod），真 client 連線，實際走完一趟回程，看 HOME 門的區別、唯一門與牆、B 的量子膜和回家標題；不能用測試環境抵用（規格 :348；plan :422）。

1. 依「環境」第 6 點開 release 伺服器，看伺服器 log。
   預期：mod 清單有 `quantumchamber`，沒有 `quantumchamber-testmod`；沒有 mixin 套用錯誤（例如 `InvalidInjectionException`）。精確的 `Missing data pack quantumchamber-testmod`，以及世界在開發環境建立時的 `Missing data pack fabric-gametest-api-v1`，只算過期存檔警告（AGENTS「檔案與測試安全」；M6 清單 :19）。
2. client 依「環境」第 7 點連線（同版），在這台伺服器上照 H01 第 1～7 步走完一趟。
3. 截圖比較 A 的一般走廊候選門（紫色面板）與 B 回程走廊的 HOME 門（青色面板）。
   預期：HOME 門與一般門只差門板中央的顏色，外框與基岩底層相同（note :1333；README :61）。
4. 在回程走廊左右走、換頁。
   預期：只有一扇 HOME 門，其他門位是牆（規格 :95–:96）。牆的外觀規格沒有規定，記錄實際樣子。
5. 截圖 B 門口準備中與開通後的量子膜，以及到 A 時的標題。
   預期：量子膜沿用 M5 外觀（回程只對 HOME 門做最小區別）；到 A 時「已回到原本世界。」（規格 :51、:221；README :41）。

| 子項 | 結果 | 備註／證據 |
| --- | --- | --- |
| 1 伺服器 mod 清單、無 testmod、無 mixin 錯誤 | PASS | 「Loading Minecraft 1.21 with Fabric Loader 0.17.2」「Loading 42 mods」含 fabric-api 0.102.0+1.21、quantumchamber 0.1.0-SNAPSHOT，沒有 quantumchamber-testmod；InvalidInjection／Mixin 錯誤／ERROR 都是 0；世界在 dedicated 新建，沒有 Missing data pack 警告 |
| 2 release 伺服器完整回程 | PASS | 17:15:46 P1 從 B 關門進回程走廊 → 17:16:31 點 HOME → 回 B → 17:16:42 過膜回 A、標題「已回到原本世界。」；同一台伺服器另有 H03、H07、H02 e～g 共 8 趟回程收據 |
| 3 HOME 門青色面板可辨識 | PASS | 一般候選門是淺紫色面板、HOME 門中央是青色，外框與基岩底層相同（`171318-QC_A-h05-3-candidate-door.png` 對 `171609-QC_A-h05-3-home-door.png`；F3 home_marker=true） |
| 4 唯一 HOME 門、其他是牆 | PASS | 東側全是牆、西側只有一扇 HOME 門（`171555-QC_A-h05-4-east.png`、`171600-QC_A-h05-4-west.png`）；牆的樣子是和走廊牆面相同的基岩 |
| 5 量子膜與回家標題 | PASS（部分） | 可穿過的膜（青紫色，與 M5 外觀相同；`171632-QC_A-h05-5-B-membrane-1.png`、F3 membrane=passable_x）與回家標題已截到。回程的準備中（不可穿過）膜沒截到：每一趟回程 log 的 sealed 與 passable 都在同一秒 |
| client 用哪一種（開發 client／啟動器＋release JAR） | — | 開發 client：P1＝`runClient`（QC_A，run/client-base）、P2＝`runClientRender`（QC_B，run/client-render），與 release JAR 同一個 HEAD 996e5d7（code c1bcd9b），不帶 testmod |

## H06 親手開關一次門才再出發

**要做什麼**：三種情況結束旅程之後，都確認不會自動出發，親手開關一次門才出發（規格 :540；plan :582）。

1. **A 探索中，準備期間參與者關門**（單人）：從 A 出發、在一般走廊選門、回到 A 後門口還是不可穿過的膜時，點 A 的門（膜）。
   預期：這次塌縮結束、門被系統關上（門口有人時改為一般開門）（M5 規格 :455）；人在艙內、帶藥效、A 有電、門關著也不出發，比較器 3；親手開門不會出發，再親手關門才出發（規格 :425、:431–:432；README :43；`prepare_participant_close_requires_player_reclose_windows`）。出發後喝牛奶回 A。
2. **回家到 A 時 A 的門關著**（輪次二，順便完成 H01 的 A 門關閉觀察）：P1、P2 從 A 探索，P1 過膜、P2 留在 A；通道結束、A 門依 M5 一般開啟後（M5 規格 :673），P2 走到艙外、從 Controller 把 A 的門關上（出發要完整入艙，人在艙外不會出發，規格 :42）。P1 從 B 回程、過膜。
   預期：
   - 系統不替 A 開門、不改落點、不做碰撞或安全高度判定，P1 落在 A 同座標（規格 :215、:361）。落點剛好在關著的門格裡時，畫面、移動與傷害（例如窒息）未確認，操作時觀察並記錄；若需要改玩法，先回報使用者（規格 :361）。
   - 收尾後 P1 進到 A 艙內（若卡在門格要用 `/tp`，記為佈置），帶藥效、A 有電、門關著也不出發，比較器 3；親手開一次、關一次才出發（規格 :427；`home_arrival_requires_player_reclose_at_a`）。
3. **B 的參與者關門取消回程**（單人）：從 B 回程、選門、被送回 B 後，門口還是不可穿過的膜時點 B 的門（膜）。
   預期：回程結束（這一段有沒有提示未確認，操作時觀察並記錄）；門口沒人時門被系統關上，有人時改為一般開門；B 比較器 3、不自動再出發；親手開一次、關一次才重新檢查並進走廊（規格 :280、:428；`home_b_door_participant_cancels_during_prepare_and_passage`；`entry_closure_latches_b_until_player_recloses`）。準備階段通常很短，若來不及、點的時候膜已可穿過（比較器 15），同樣會結束回程，另會收到「量子通道已關閉。」，記錄實際是哪一段（規格 :280；`home_arrival_title_and_closed_notice_skip_arrived`）。

| 子項 | 結果 | 備註／證據 |
| --- | --- | --- |
| 1 A 探索準備期間取消後要親手開關 | PASS | 第一次（16:45:51）取消成功，但我在取消後連點右鍵約 3 秒，把系統關上的門又打開了（玩家由關切成開，不解鎖），這次不採計門的最終狀態。重做（16:47:33，等 log 出現 sealed 才只點一下）：log「PREPARE 期間參與者關門，塌縮已結束」；門關著（系統關）、latch 1b、IDLE、比較器 3，有藥效、有電 10 秒以上不出發；16:48:51 親手開門仍不出發；16:49:12 親手關門才出發；之後喝牛奶回 A |
| 2 回家到 A（門關著）：落點實況、要親手開關 | PASS | 輪次二：P1 過膜、P2 留在 A，通道到期 A 門一般開門後 P2 站上艙外石柱，從 Controller 關上 A 門。17:16:42 P1（切成生存模式）從 B 過膜：落點與畫面見 H01 最後一列（門格內，被推進艙內約 1.1 格，無傷，系統不開門）。之後 A latch 1b、比較器 3、門關、有藥效，5 秒以上不出發；親手開門不出發；17:17:39 親手關門才出發。補充（輪次一 16:44）：回家時 A 門是開著的，這時玩家只親手關門一次就出發，符合規格 §A「由開切成關時解鎖」 |
| 3 B 參與者取消後要親手開關 | PASS | 17:01:00 選定回 B，用 log 觸發點 B 門，但 PREPARE 與 PASSAGE_READY 同一秒，實際落在**通道期間**：log「PARTICIPANT_CLOSED，DoorGoal=CLOSE_IF_CLEAR_ELSE_OPEN」、門口沒人所以 B 門關上；動作列有「…關閉」（被聊天列遮住一半，H07 第 3 步同樣情況截到完整的「量子通道已關閉。」）；B 比較器 3、latch 1b，有藥效不出發；親手開門不出發，17:01:59 親手關門才出發 |

## H07 回程期間的 B 門

**要做什麼**：回程期間外人開關 B 門被拒並看到提示；參與者在準備期間關 B 門取消回程，家艙解除占用（規格 :541）。規格也寫明：等原艙載入的那段等待一般遊玩很難重現，人工只觀察原艙預載或 B 準備膜這段短窗口，那段等待由自動驗收負責（規格 :541）。

1. P1 在 B 艙內、P2 站在 B 艙**外**（P2 若在艙內，會被一起帶走或擋住出發）。P1 帶藥效關門、在走廊點 HOME 門、回到 B。
2. 膜開通（比較器 15）之後，P2 從艙外點 B 的門（膜）或 Controller。
   預期：被拒，門不變（膜仍可穿過），P2 看到「這座艙已有旅程進行中」；回程不結束（規格 :465；`home_b_door_refuses_non_participants_while_owned`；`entry_owned_door_and_unmanned_closure_and_seal_release`）。P2 走過可穿過的膜不會被傳送（規格 :215；`two_players_one_crosses_one_stays_riding_and_outsiders_never_cross`）。之後讓 P1 過膜回 A 或等到期。
3. 再從 B 回程一次（B 收尾後要親手開關一次門）。P2 離開 B 的門口（門口有人或艙內有外人時不會套上不可穿過的膜，M5 規格 :452）。P1 選門回到 B 之後，趁門口還是不可穿過的膜（比較器 11）時點 B 的門。
   預期：同 H06 第 3 案，回程結束、門依規則關上或改一般開門（規格 :464、:280）。
4. 確認家艙已解除占用：看 `data/quantumchamber_home_receipts/` 多一個收據；P1 在 B 親手開關一次門後能正常開始新的回程（原艙若仍被占用，會被拒）（規格 :172、:186）。

| 子項 | 結果 | 備註／證據 |
| --- | --- | --- |
| 2 外人按 B 門被拒、看到提示 | PASS | 17:25:20 P1 選定、B passable、比較器 15；P2 在 B 艙外 (403.5,121,397.5) 右鍵膜 → 動作列「這座艙已有旅程進行中」（`172525-QC_B-h07-2-refused-1.png`），膜仍 passable_x，回程沒結束；P2 走過膜到 (403.5,121,402.68)，仍在 Ux，沒被傳送。P1 不過膜，17:26:20 到期，P1 畫面「量子通道已關閉。」 |
| 3 參與者準備期間關門取消（記實際是哪一段） | PASS | 實際是**通道期間**（比較器 15）：17:27:58 選定時 PREPARE 與 PASSAGE_READY 同一秒，準備期間抓不到（也試了 log 觸發的快速點擊，程式沒送出點擊）。17:28:12 P1 點 B 門 → PARTICIPANT_CLOSED、B 門關、比較器 3、latch 1b、畫面「量子通道已關閉。」（`172813-QC_A-h07-3-cancel-1.png`）；P2 先移到 (403.5,121,393.5)，不在門口 |
| 4 家艙解除占用 | PASS | 收據多 `08e0dfdc-….dat`；P1 親手開門（latch 仍 1b、不出發）後親手關門，17:29:02 新回程照常通過原艙檢查進走廊，原艙沒有被占用 |

## client log 檢查

**要做什麼**：進回程走廊、看到 HOME 門之後，檢查 client log 沒有模型載入錯誤（plan :713；T5-1 審查 M-4，note :1340）。輪次一（開發 client）與輪次二（H05 用的 client）各查一次。

1. 進回程走廊並看到 HOME 門後，正常退出 client。
2. 搜尋這次 client 啟動以來的 log（含輪替出的 `.log.gz`）：`Select-String -Path <log> -Pattern 'Missing model|Unable to load model'`。
   預期：0 筆（plan :713）；HOME 門在畫面上正常顯示青色面板（note :1333）。

| 輪次 | log 路徑 | 命中筆數 | 結果 | 備註 |
| --- | --- | --- | --- | --- |
| 輪次一 | client-base 本次兩段 log，複本 `logs/r1-client-session1-latest.log`（含 H01 看到 HOME 門）、`logs/r1-client-session2-latest.log` | 0／0 | PASS | HOME 門畫面上是青色面板。同檔 M6 lifecycle WARN、InvalidInjection、testmod 也都是 0 |
| 輪次二 | P1 `logs/r2-clientA-latest.log`、P2 `logs/r2-clientB-latest.log`（另查伺服器 `logs/r2-release-server-latest.log`） | 0／0（伺服器 0） | PASS | 兩個 client 都進過回程走廊、看過 HOME 門 |

## 本輪實際操作（執行後填寫）

- 基準：HEAD `996e5d7c2a85bb5d2f88d366ead5f0646452141e`；`git diff --stat c1bcd9b HEAD -- src scripts .github build.gradle gradle.properties` 無輸出，code pin `c1bcd9b`。release JAR `build/libs/quantumchamber-0.1.0-SNAPSHOT.jar`（`gradlew remapJar` 全部 UP-TO-DATE），SHA-256 `06201CA6B578F37BFB380C5970B29449D71CBE9313726B3ABD2510A14EB2E3B3`，677 entries／629 classes，testmod／gametest 0（只命中合法的 `ModPresenceProbe`）。client：兩輪都用同 HEAD 的開發 client（`runClient` QC_A；輪次二另加 `runClientRender` QC_B），不帶 testmod。輪次二伺服器：repo 外 `C:\Users\Ben\Documents\QC-acceptance-evidence\release-server-2026-12-04-m7\`，Fabric 官方 server launcher（loader 0.17.2／launcher 1.1.2，SHA-256 5B993982…D9D8B，與 M6 相同）、原版 server.jar（SHA1 450698D1…DD1BA）、`mods/` 只有 fabric-api-0.102.0+1.21（SHA-256 7EC0E5A1…3F26）與上述 release JAR；eula.txt 比照 M6 寫 true。時間 2026-12-04 16:18～17:43（本機時間，未跨午夜）。
- 操作者與授權：Claude 代操作（Ben 授權）。授權：使用者 2026-12-04 選「由 Claude 代操作（建議）」，範圍是鍵鼠自動輸入＋截圖＋唯讀指令，可在新建測試世界改檔、可下載 Fabric 官方 server launcher（原文見 SDD `user-t8-smoke-operator-ruling-20261204.md`）。本輪實際下載了 server launcher 一次。工具：`C:\Users\Ben\Documents\QC-acceptance-evidence\tools\2026-12-04-m7\mc-drive.ps1`（M6 版複本，只改 EvidenceDir 與 LogPath）。
- 世界：輪次一 `run/client-base/saves/QC-M7-SP-20261204`（新建，seed 20261204，創造、允許指令、和平）；第一趟回程前備份 `…\2026-12-04-m7\world-backup\QC-M7-SP-20261204-pre-return\`（80 檔，manifest SHA-256 929A7027717032D089590EE9339B70B67EBFBAD595AB5CDC016D1E2109BAB426），收尾複本 `…-final`（157 檔，manifest 6FDC65B2488524937497939CE8723E6A3A7D4B3E0E84E2D704AEC99A1C03E900）。輪次二 dedicated 新建 `QC-M7-MP`（seed 20261205），收尾複本 `world-backup\QC-M7-MP-final\`（123 檔，manifest 649B70FA970972DAE579334A1D7A661698CA70FF1EB7D58CBE6316CBE9BFF1F3）。`run/` 內既有的 gametest 等目錄沒有動；`run/client-base`、`run/client-render` 開工前不存在，由本輪新建；受保護世界沒有開啟。
- 受控佈置：gamerule doDaylightCycle／doWeatherCycle／doMobSpawning=false、time noon、weather clear；keepInventory、doImmediateRespawn 維持預設 false。夜視 infinite（牛奶、死亡後重給）。量子態一律用 `/effect give … quantumchamber:quantum_state 900`（H04 第 3 步 20 秒），沒有釀造或喝藥水。`/fill`、`/setblock` 建平台、艙、比較器、紅石方塊與箱子；B 端的平台、比較器、紅石方塊也用 `/setblock`。切斷／恢復 A 供電用清單的做法 (2)（`forceload` ＋ `setblock`）。`/tp` 只用在一般世界與艙內（走廊內沒用過）；輪次二用 `/execute in <U> run tp` 把兩人放進 B、把 P2 放到 A 艙外的石柱上（石柱 (403,121..124,396) 是為了從艙外點到 Controller 而加的）。H06 第 2 案 P1 過膜前切成生存模式，之後切回創造。
- 偏差與意外：
  1. 進世界後第一批指令被注音輸入法吞掉，改用工具的 `imeoff` 後正常。
  2. H01 子項 3、5 沒看到「正在檢查原艙…」（H01 時被 Controller 字句「條件已齊，等待啟動。」蓋過或 A 已載入）；H02-a 有看到。
  3. 送回 B 的位置不是出發點（見 H01 子項 5）。清單原寫「全員被送回 B 艙內出發時的位置」，實際是 B 艙內門邊的固定點、朝向是出發時的朝向；預期文字未改，只在備註記錄。
  4. 回程的 PREPARE（不可穿過的膜、比較器 11）每一趟都和 PASSAGE_READY 在同一秒，人工看不到；H06 第 3 案與 H07 第 3 步都落在通道期間（清單已允許並要求記錄是哪一段）。
  5. H06 第 1 案第一次操作時，取消後的連點把門又打開，已重做並註明。
  6. H04 第 4 步輪次一的牛奶沒喝下去（原因未查），改在輪次二補做。
  7. H04 第 7 步走廊死亡時 server 有一則 WARN 並附 `IllegalStateException`（「活動中的 B 身分或完整 cohort 效果失效」），行為照 note 的描述收尾；是否該降級成不帶 stack trace，交 controller 判斷。
  8. H03 第 3 步「未確認」的實測結果：P1 在 A 親手關門清掉 latch 後，回程到期收尾的下一 tick A 就自動出發（P1 有藥效、在艙內、門關著）。
  9. 輪次二開工時 `/tp @a` 早於平台鋪好，兩人掉到地面；17:24 誤把 P2 傳到主世界，隨即改正。P2 的關閉提示前兩次沒截到，重做 H03 兩次。
  10. 輪次二沒有在第一趟回程前備份 MP 世界（新建的測試世界），只做收尾複本。
  11. 選做未做：H02 f 的「收尾後拆 A」、H04 第 5 步「檢查中 `/reload`」；H02 g 的「藥效已過期要補喝」沒測。
  12. 沒有崩潰、沒有原因不明的視角改變或方塊破壞。
- 證據資料夾：`C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-04-m7\`（截圖、`notes.md`、`logs/`、Gradle 與伺服器輸出、`world-backup/`），`evidence-index.json` 共 525 檔、293,455,298 bytes，以 `verify_index.py` 逐檔核對 bad 0／missing 0；`evidence-index.json` 的 SHA-256 `B0088D35F51BE62C7B5045F07B2A232F97BD29AE0FF6E5B7B8283327F46FD615`。
