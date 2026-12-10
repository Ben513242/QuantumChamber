# QuantumChamber

> **M8（連續穿越）已完成並整合（2026-12-10）：** main 以 `--ff-only` 前進到 `197a132` 並建立 tag `m8`（使用者 2026-12-10 同意）；開發分支 `codex/m8-continuous-travel` 保留，M8 工作樹在整合狀態文件 push 之後退役。T1～T15（含 T12A）已結案（最終 code pin `531cf14`，2026-12-10）：玩家可以從任一站的投影艙再出發、一站接一站往下走，也可以從任一站直接回原艙。整分支規格、品質兩席審查都沒有 Critical／Important；本機完整回歸 `run-all-63cb81bd…`（2 時 22 分）自然 `END ALL exit=0`；同 SHA CI run 48323375571（`531cf14`）attempt 1 的 12 個 job 全 success；人工 smoke 於 2026-12-09 由 Claude 代操作（使用者授權）：H01～H03、H06～H09 PASS，H05 第一次 FAIL（提示被蓋掉），修正後重驗 PASS，H04 未驗（前半做不出來，有自動測試涵蓋）。結案文件 `197a132` 的同 SHA CI 48453800363 attempt 1 的 12 個 job 全 success。玩法見下方「M8 連續穿越」，範圍與證據見 [M8 實作紀錄](docs/implementation-notes/2026-12-06-m8-continuous-travel.md) 與 [M8 人工 smoke 清單](docs/manual-acceptance/2026-12-06-m8-manual-smoke.md)。

> **M7（正規回程）已整合（2026-12-05）：** main 以 `--ff-only` 前進到 `f2b2c1c`，annotated tag `m7` 指向該版本，兩者已推送；分支 `codex/m7-return-home` 保留，工作樹已退役。玩家可以從投影艙 B 正常啟動回程，回到原艙 A（最終 code pin `c1bcd9b`）。整分支規格、品質兩席審查都沒有 Critical／Important；人工 smoke 於 2026-12-04 由 Claude 代操作（使用者授權）執行兩輪，H01～H07 與 client log 檢查的結果都是 PASS。玩法見下方「M7 正規回程」，版本差異與已知限制見「M7 發行說明」，範圍與證據見 [M7 實作紀錄](docs/implementation-notes/2026-11-13-m7-return-home.md)。T5 起（2026-11-24）只以 Windows 驗證，Ubuntu CI 照跑但不採計；Linux／Ubuntu 上的問題歡迎他人處理。

> **M6 已整合（2026-11-12）：** annotated tag `m6` 指向 `53573fc`；main 之後只以文件與驗證腳本修正快轉到 `2255027`，兩者已推送。平行宇宙只有主世界，Nether／End 共用原版。完整證據、已知限制與實際 refs 見 [M6 實作紀錄](docs/implementation-notes/2026-10-24-m6-universe-generation.md) 與 [M6 人工 smoke](docs/manual-acceptance/2026-10-24-m6-manual-smoke.md)。

> **M5 已整合（2026-10-24）：** main 已包含 `a2d2b40`，annotated tag `m5` 指向該版本，兩者已推送。塌縮與單向通道、F7、人工 smoke 與獨立 review 均已完成（Critical／Important 0）；純整合狀態文件依本輪裁示採計程式相同的 `f99ce66` 雙平台／同 SHA 兩次 Ubuntu CI。完整證據、已知限制與實際 refs 見 [M5 實作紀錄](docs/implementation-notes/2026-10-01-m5-collapse-passage.md)。

> **功能分支 `feature/m1-chamber`（M1–M4）狀態，驗收分層記錄：** 以下都已實作，並完成自動 gate 與逐 task review：
>
> - M2 左右走廊、入場保留 QuantumState Buff、任一凍結參與者 Buff 失效則整組返還。
> - M3-A 動態 Universe backend 與 M3-B server-side transfer readiness。
> - M4 候選門。
>
> M1（含 M1.1）與 M1.2 的全 feature final review 已完成；M3-A、M3-B 與 M4 另各自通過 whole-branch review（Critical／Important 0）。2026-09-29 另完成 M1–M4 整分支 final review（同時作為 M2 的整分支 final review），找到的 7 項 Important 已由 integration fix rounds 1–3 修正並 re-review；2026-09-30 人工驗收途中發現的入場 bug 由 integration fix round 4（`ba854e8`）修正並 review，見 [M1–M4 整合審查紀錄](docs/implementation-notes/2026-09-29-m1-m4-integration-review.md)。M1／M1.1／M1.2／M2／M4 的人工驗收已於 2026-09-30 記錄（[M1–M4 人工驗收清單](docs/manual-acceptance/2026-09-24-m1-m4-manual-acceptance.md) E 段：無 gate waiver，結論可合併）。記錄結果的 docs commit `9bce72e` 在 GitHub Actions run `36691210399` 的 Ubuntu 與 Windows job 都通過後，2026-09-30 以 `--ff-only` 合併 main（`ddc8b1e..9bce72e`），並建立 annotated tag `m1-m4`。實際 CI、合併與 tag 狀態以 GitHub Actions、`main`／tag 為準。M2 當時的跨 JVM 持久化與產物 gate 見 [M2 當時修訂狀態](docs/implementation-notes/2026-09-18-m2-revision-status.md)。

QuantumChamber 是一個以伺服器權威為核心的 Minecraft Fabric 模組原型；其長期設計目標是支援具持久狀態的量子疊加 Chamber 與平行 Universe。

## M2 供電走廊

功能分支 `feature/m1-chamber` 已接上左右走廊、群體換頁與安全返還：外部先供電，玩家完整入艙、關門且全員具 QuantumState 後，進入固定的 `quantumchamber:superposition` 世界，保留當前效果與自然倒數。喝藥的瓶子消耗遵循原生規則；入場不另消耗 Buff。任一凍結參與者的效果自然到期或被牛奶解除，全組返回同一原艙且不退款藥效。仍 HIGH 時原艙保持保護；全員補喝、關門並滿足資格可建立新 SID。LOW 時先完成玩家與有價物品返還、租約清理，再解除保護；離線或來源身分不符持續 pending。返還期間只凍結尚未返還的玩家：已返還者回到原艙就能正常移動與互動，但原艙保護與比較器 11 維持到全員收尾，收尾前也不能開新 session；離線者重新連線後的下一 tick 才返還。

M1–M5 的已合併版本請從主 checkout `C:\Users\Ben\Documents\minecraft QuantumChamber` 啟動 `start-client.bat`，測試新版本仍使用世界複本。M5 開發工作樹是指定退役目標，不作為日後啟動入口。完整 M2 流程與原人工驗收結果見 [M2 操作與驗證紀錄](docs/implementation-notes/m2-corridor.md)。

走廊是有限局部頁面與外觀延伸，本身仍是固定的 `quantumchamber:superposition` 世界。main 的 M5 已把 checked 候選收據接成塌縮與單向跨宇宙通道；玩法及已完成的人工驗收見下節。

走廊世界只接受玩家、掉落物、投射物與經驗球。在走廊內使用船／箱船、礦車、盔甲架、物品展示框／螢光物品展示框、畫、生怪蛋、裝有生物的桶、終界水晶、拴繩或滯留型藥水會被拒絕，物品不扣，actionbar 顯示「量子走廊內不能放置船、盔甲架、展示框、生物等實體；物品未消耗。」。以生成方式（例如 `/summon`、蛋孵出的小雞）進入走廊的其他 entity 會被拒絕，不會出現在走廊；以跨維度傳送（傳送門、`/tp`、`/execute in … run tp`、`/spreadplayers`）送進來的會被拒絕並留在原處。這些指令被拒時，原版仍會顯示成功（已知限制）。經驗球比照掉落物跨頁面保留、返還時送到原艙中央；肩上的鸚鵡在走廊內不會被放下，返還後仍在肩上。入口艙的正面門位於走廊牆面，在走廊內保持關閉；入口 Controller 在正門正上方、兩側與內側是基岩，原版 client 瞄不到，修改版 client 送出的切換請求也一律拒絕。

M4 當時，完整側門右鍵只會 checked 鎖定候選，門保持關閉、不配置 Universe；返還後的 DORMANT 收據把原艙封鎖，等待 M5 接手。M5 沿用該收據續行，不重抽候選；M4 的歷史行為與證據見 [M4 候選門紀錄](docs/implementation-notes/2026-09-21-m4-candidate-doors.md)。

**不可降版與存檔檔案**：M4 曾把 session journal 寫成 schema 3，M4 之前的 build 不能讀。M5 第一次完成 M5 authority 初始化後的 checked 寫入會把 journal 升為 schema 4；此後 M4 build 讀取會 fail closed。M5 的 `data/quantumchamber_universe_allocations.dat` 與 `data/quantumchamber_projections.dat` 不可刪除或用舊備份覆蓋。測試新版本請用世界複本。

首次確認 HOME 的 ARMING 寫入會將熱 journal 升至 schema 6。旅程結束後即使熱 journal 清空，也會保留版本 6。舊版無法讀取此存檔。請在升級前備份整個世界，並一併保留單趟回程收據 `data/quantumchamber_home_receipts/<sid>.dat`。M8 起，存檔裡還有從投影艙出發、還沒結束的旅程時，不能用 M7 版開啟（見下方「M8 連續穿越」的「存檔與降版」）。

2026-09-30 已記錄人工驗收：單人玩法（清單 A、B-0、B-1、B-3、B-6）、近玩家 seam（C-4）、shader 與 GPU（B-2：Sodium 0.6.13、Iris 1.8.8、Complementary Reimagined r5.9.3，RTX 4090）都是 PASS；32 chunk 遠望與手持照明依使用者 2026-09-24 的回報採計（清單 D 段，沒有 build 紀錄）。合併 main 前的完整 gate 順序見 [AGENTS.md](AGENTS.md)「下一步」。

逐項人工驗收步驟、預期結果與紀錄欄位見 [M1–M4 人工驗收清單](docs/manual-acceptance/2026-09-24-m1-m4-manual-acceptance.md)。

## M5 塌縮與單向通道

在 Overworld 側門選好候選之後，參與者先安全回到原艙；目的地準備期間門口是不可穿過的量子膜，準備完成才可穿過（比較器 15）。NEW／EXISTING 會在相同座標到達目的宇宙，畫面中央分別顯示「你已進入新的宇宙。」／「你已進入另一個宇宙。」；目的地是同 seed 的原始地形，**不是來源世界的複製**，身後的基岩投影艙不能啟動。SOURCE 候選只會塌縮並讓門一般開啟，不配置宇宙或傳送。M5 量子膜、兩軸向光影與跨越畫面已由 [人工 smoke](docs/manual-acceptance/2026-10-01-m5-manual-smoke.md) 實際驗收並經獨立 review。

通道在全員跨過、約 60 秒到期、參與者關門或斷電時結束；已跨過的人不再收到「量子通道已關閉。」。本切片沒有正規回程、目的地預覽、完整 Nether／End family 或在當前宇宙重生；非參與者與騎乘中的參與者不能藉膜傳送，物品與坐騎不跟隨。新的 Nether／End 側門選擇會被拒絕。重啟後在原艙內登入，來源艙載入完成時會照原收據續行；玩家不必為此再進出一次。`ALREADY_SELECTED` 的「候選已鎖定。」在真 client 不保證看得到，請以實際收據與後續塌縮判斷。M7 T4A 起：參與者在目的地準備期間或通道期間關門、結束這次塌縮之後，即使艙仍有電、門關著、全員仍有藥效，也不會立刻再出發，Controller 停在 `IDLE`（比較器 3）；要有玩家親手把整面門打開、再關上一次才會再出發。系統代關的門、指令或其他 mod 直接寫方塊、斷電再供電、停用再啟用與 `/reload` 都不算（指令與其他 mod 的寫入，GameTest 以授權的直接寫方塊代表；已供電的艙受保護，`/setblock` 本身會被拒絕）。

永久原因的 SEALED 會讓原艙維持封鎖，管理員需看 ERROR；玩家仍可照一般方式開門離開。M7 T4A 起，這座艙的紀錄全部是已確認的永久封存時，管理員可以解除佔地：把原艙停用（雙手空手蹲下右鍵 Controller，切換 `Enabled`）並斷電，Controller 會進入 `OFF`（比較器 0）、解除保護，之後以創造模式拆除 Controller；也可以在原地重建，新艙取得新的 UUID。玩家拆除只限創造模式。GameTest 以 `ChamberLifecycleService.setEnabled` 停用、以原生 setter 移除 Controller，與玩家蹲下右鍵、創造模式拆除在程式上等價（讀碼判定，不是實跑）。封存紀錄原樣保留在 session journal，不歸檔、不刪除，這趟旅程本身仍沒有出口；重新啟用或供電就回到保護。ERROR 訊息會附上這條解除路徑。Windows 原子移動短暫 `AccessDeniedException` 依既有 fail-closed 與退避處理，外部持有者未查明。其他已知限制、存檔上限與模組接點見 [M5 實作紀錄](docs/implementation-notes/2026-10-01-m5-collapse-passage.md) 和 [相容性說明](docs/implementation-notes/compatibility.md)。

已採計的本機完整 gate 基準為 default 179（其中 Windows 89）、legacy 1、M5 GameTest 60、JUnit 666（2 skip）、M5 跨 JVM collapse probe 69 phase（31 HALT）、release 432 entries／385 classes、sources 226；完整 root、其他項目與本輪最終結果以 [驗證 README](scripts/verification/README.md) 為準。已知偶發包括 Windows 原子移動拒絕、`m2_task4_disconnect_io` 多一則 WARN、走廊 test 未收尾引發 `m2_pin_capacity` 連坐，以及跨午夜的 log 輪替；失敗 root 必須保留，歸屬見 [M5 handoff §6](docs/handoffs/2026-10-21-m5-wrapup-to-m6-codex.md)。

## M7 正規回程

從原艙 A 探索到平行宇宙之後，可以從身後的投影艙 B 正常啟動回程，回到 A 的同一個位置。本節依 2026-12-04 人工 smoke 與規格／自動測試寫，不是每一點都經人工實測；逐項步驟與結果見 [M7 人工 smoke 清單](docs/manual-acceptance/2026-11-13-m7-manual-smoke.md)。M8 起（分支 `codex/m8-continuous-travel`，還沒合併 main）出發規則、走廊與幾則提示不同，下面標「M8 起」；從投影艙前往下一個宇宙，見下方「M8 連續穿越」。

**怎麼回家**

1. 在 B 的 Controller 旁接紅石供電。供電後 B 的比較器是 3，表示已認出是這座原艙的合法投影；供電後仍是 0 就是認不出（或原艙已被拆除），不能出發。M8 起出發不看 A：A 沒電、停用或結構不完整，都不影響從 B 出發，只會在點 HOME 門時被擋；A 所在的區塊沒有載入也照樣出發，點 HOME 門時會暫時載入 A 來檢查（M7 時兩端都要有電，A 也要啟用）。
2. 全員帶著未到期的量子態藥效，完整進入 B，親手關門（門開著時點 Controller），就進入走廊（B 比較器 11）。M8 起出發時不檢查 A，不會出現「正在檢查原艙…」（M7 時 A 所在的區塊沒有載入，會先顯示這句，B 比較器 7）。
3. 走廊裡有一扇 HOME 門：門板中央是青色（一般艙門是紫色），在入口旁的下一個門位，往左右走或換頁都不會出現第二扇。M8 起其他門位都是一般門，可以前往下一個宇宙或留在 B（見下方「M8 連續穿越」）；M7 時其他門位都是牆。
4. 點 HOME 門，A 的檢查通過（通常立刻有結果）就開始回程：全員被送回 B 艙內，依整組的出發位置排序，從靠門那一排起分配艙內的地板格（單人時每次是同一格，不一定是出發時站的那一格），朝向沿用出發時的朝向。M8 起，檢查期間其他人點門會看到「已有人在選回家門」；A 不能回家時，點門的人收到原因、人留在走廊，一般門照常可以選。
5. B 門口先是不可穿過的量子膜（準備中，比較器 11），變成可穿過（比較器 15）就是通道開了，約 60 秒。實測準備通常在同一秒就完成。通道開著時，參與者不要點 B 的門或 Controller，否則會結束這次回程。
6. 走過量子膜，回到 A 的同一個 XYZ 與朝向，畫面中央顯示「已回到原本世界。」。回程不寫入、不清空 A 的方塊與容器。A 的門關著時，系統不替你開門，也不找安全落點；實測落在門格內，被原版推進艙內約一格，沒有受傷。
7. 收尾：全員過膜，或約 60 秒到期。沒過膜的人留在 B，收到「量子通道已關閉。」；已到 A 的人不會被拉回，也不再收到這句。B 的門變成一般開門，世界的 `data/quantumchamber_home_receipts/` 多一個收據檔。

**要親手開關一次門才會再出發**

- 回家到 A 之後、B 的回程收尾之後、參與者在準備或通道期間關門結束旅程之後：就算艙有電、門關著、全員有藥效，也不會自動出發（比較器 3）。要玩家親手把門打開、再關上一次。系統代關的門、指令改方塊、斷電再供電、停用再啟用、重啟、`/reload` 都不算。
- 回家時 A 的門如果是開著的，親手關一次就會出發。
- 反過來，通道還開著時在 A 親手開關過門，A 的鎖就已解除：回程收尾後，若有人在 A 艙內、帶著藥效、門關著，A 會立刻自動出發。不想被帶走，先喝牛奶或把門打開。
- 還沒選門就被整組送回 B（喝牛奶、藥效到期）時，藥效不退回、也不上鎖，條件齊了會立刻再出發。選門之後才喝牛奶，不會取消回程。
- 在走廊內死亡：走廊掉落的物品送回 B 艙內；按重生之後被送回 B（自動測試與先前實測是先到主世界出生點附近、再送回 B；設了床時的落點沒有驗過）。停在死亡畫面不按重生時，艙一直被占用，按重生後才釋放。

**會看到的提示與常見拒絕原因**

- 「原艙沒有供電，無法回程。」：A 沒電。M8 起只在走廊點 HOME 門時出現：門不開、人仍在走廊，恢復供電後再點一次，或改點一般門。選門之後 A 才斷電，不影響這趟回程。（M7 時關 B 門也會出現，就不進走廊、藥效不扣、人不動；A 修好後要在 B 親手開關一次門。）
- 「這座艙已有旅程進行中」：回程期間外人點 B 的門或膜（門不變，外人走過膜也不會被傳送），或在一端關門時，另一端正在旅程中。
- 「回程已停止，回家的選擇已保留。」：選門之後管理員把 A 停用；還沒過膜的人留在 B，B 的門變成一般開門。管理員會看到「原始艙體已停用；仍供電或返還中會保留保護，斷電返還完成後可拆改。」，收尾還沒完成時則是「原始艙體已登記停用；回程停止仍在收尾中。」。
- 旅程中 A 受保護、拆不掉：生存模式顯示「無法拆除：請先斷電完成返還，再使用創造模式。」，創造模式顯示「請先斷電並等待載入協調與返還完成。」。
- 用 Controller 關門時，拒絕原因的提示（「這座艙已有旅程進行中」，以及 M8 的「原艙已拆除，這座投影艙不能再出發。」「無法確認這座投影艙的身分，不能出發。」）在 M7 與 M8 修正之前，會被 Controller 自己的狀態字句（例如「艙門已切換；…」）蓋掉；M8 起已修正，這三句都看得到（2026-12-09 人工 smoke 發現原艙已拆除的那句被蓋掉，修正後重驗看得到；另外兩句由自動測試確認）。M7 時被蓋掉的「正在檢查原艙…」，M8 起出發時不再出現。
- 下列提示由程式與自動測試確認，2026-12-04 人工 smoke 沒有遇到：
  - 「原艙檢查逾時，請稍後重試」：A 約 10 秒內載入不了。M8 起只在點 HOME 門時出現，再點一次 HOME 門就是重試（M7 時出發前的檢查也會逾時，停服時正在檢查的人也會收到，要在 B 親手開關一次門重試）。
  - 「原艙已停用，無法回程。」「原艙結構不完整，無法回程。」「原艙已拆除或身分不符，無法回程。」：A 停用、結構不完整、被拆除或身分不符。
  - 「無法確認這座投影艙的身分，不能出發。」（M8 起的字句；M7 是「無法確認這座投影艙的原艙，不能回程。」）：B 認不出（比較器 0），親手關門時出現。
  - 「新走廊還在生成，請稍後再點一次。」：等一下再點 HOME 門。
  - 「回程選擇沒有完成，請稍後再點一次門。」：選門寫入存檔失敗（Windows 偶發），仍未選定。
  - 「傳送失敗，你仍在投影艙。」：過膜的傳送失敗，人留在 B。

## M7 發行說明

- 內容：投影艙 B 的正規回程（上節）。已合併 main，tag `m7` 指向 `f2b2c1c`；mod 版本字串仍是 `0.1.0-SNAPSHOT`。
- **client 與 server 必須用同一版**：量子艙門多了一個方塊狀態屬性（HOME 門標記），狀態數由 10 變 20；兩端版本不同時，方塊狀態對不上（混用的實際症狀沒有測）。
- 存檔：第一次確認回程寫入之後，session journal 升到 schema 6，舊版無法讀取。升級前備份整個世界，並保留 `data/quantumchamber_home_receipts/`（見上方「不可降版與存檔檔案」）。
- 玩家資料要在本機 NTFS 磁碟，否則入場會被拒（見下方 M1.2 節的 checkpoint 說明）。
- 驗證範圍：只以 Windows 驗證。最終 code pin `c1bcd9b` 的本機完整回歸自然 `END ALL exit=0`，同 SHA CI 46702435007（attempt 2）的 Windows 10 個 job 全 success；Ubuntu CI 照跑但不採計。人工 smoke（2026-12-04）分兩輪：開發 client 單人；以 release JAR（SHA-256 `06201CA6B578F37BFB380C5970B29449D71CBE9313726B3ABD2510A14EB2E3B3`）開 dedicated 伺服器，兩個開發 client 連線。
- 已知限制：M7 不做的待辦與行為限制，列在 [M7 實作紀錄](docs/implementation-notes/2026-11-13-m7-return-home.md)「M7 已知限制與技術債」表（一行一項）。玩家較可能碰到的有：用 Controller 關門時提示被蓋掉；Windows 偶發的寫入被拒之後，整台伺服器的回程會暫停，直到下一次存檔或伺服器的重試把它收斂；多人時點 HOME 門在 B 端被拒沒有提示；走廊死亡時伺服器 log 有一則帶 stack trace 的 WARN（行為正常）。

## M8 連續穿越

到了平行宇宙之後，可以從身後的投影艙再出發，到下一個宇宙，一站接一站往下走（不限站數）；在任何一站都可以點回家門，回到原艙 A。目前在分支 `codex/m8-continuous-travel`，還沒合併 main。本節依規格、自動測試與 2026-12-09 人工 smoke 寫，不是每一點都經人工實測；逐項步驟與結果見 [M8 人工 smoke 清單](docs/manual-acceptance/2026-12-06-m8-manual-smoke.md)。下面的「當站」指這一趟出發的投影艙。從原艙 A 出發的規則不變（見上方 M5、M7 節）。

**從投影艙出發**

1. 在當站的 Controller 旁接紅石供電（比較器 3）；全員帶著未到期的量子態藥效完整進入、親手關門，就進入走廊。
2. 出發不看 A：A 沒電、停用或結構不完整，都照樣出發，只有回家門會被擋；A 所在的區塊沒有載入也照樣出發，點回家門時會暫時載入 A 來檢查。
3. 同一座艙（A 和它在各宇宙的投影艙合計）同時只能有一趟旅程。旅程中 A 和其他投影艙的比較器是 11，在那些艙關門會看到「這座艙已有旅程進行中」，A 也不能出發。

**走廊**

- 入口旁的下一個門位是回家門（門板中央青色）；其餘門位都是一般門（紫色），外觀一樣，點了才知道是哪一種。和從 A 出發時一樣，一般門約 5% 是「留在這裡」、約 20% 是「已去過的宇宙」、約 75% 是「新的宇宙」；還沒有可去的已知宇宙時，「已去過的」也會變成新的。
- 以當站為準：「新的宇宙」依當站的世界設定產生（可能與當站同種子、同地形設定，可能把一般與巨大化地形互換，也可能換新種子）；「已去過的宇宙」是整個存檔已經發現的宇宙，包括別座艙發現的，但不含當站，A 所在的主世界也不會出現。
- 走得很遠之後不再出現新的一般門（見下方「已知限制」）；回家門與已經出現的門照常可以點。

**選門**

- 點一般門：先完成選擇的人算數。選定之後，還沒被送回當站的人點門不會有反應（伺服器不處理他們的互動，看不到「候選已鎖定。」）；伺服器重啟之後點門也沒有反應。選門寫入存檔失敗（Windows 偶發）時看到「選門沒有完成，請稍後再點一次門。」，仍然沒有選定，大家都可以再點。
- 點回家門：先檢查 A（通常立刻有結果，最多約 10 秒）。檢查期間其他人點任何門，看到「已有人在選回家門」；點門的人自己改點一般門，看到「正在檢查原艙…」。A 沒電、停用、結構不完整或已拆除時，點門的人收到原因（見上方 M7 節的提示），回家門鎖住，大家可以改選一般門。
- 還沒選門就中止（喝牛奶、藥效到期、斷線、伺服器重啟，或在走廊死亡）：整組回到當站，藥效不退回。

**前往下一個宇宙**

- 選了「已去過的宇宙」或「新的宇宙」：全員被送回當站艙內；當站門口先是不可穿過的量子膜（準備中，比較器 11），變成可穿過（比較器 15）就是通道開了，約 60 秒。
- 走過膜，到下一個宇宙的同一個座標與朝向，畫面中央顯示「你已進入新的宇宙。」或「你已進入另一個宇宙。」。身後是這座艙在那個宇宙的投影艙，之後可以從它再出發。
- 到的是這座艙去過的宇宙：只補外殼、Controller 與門，艙內的箱子與東西保留。到的是新的宇宙，或別座艙發現、這座艙沒去過的宇宙：投影艙第一次在那裡出現（見下方「投影艙第一次出現」），那個位置原本的方塊與容器會被清掉。
- 通道開著時，參與者不要點當站的門或 Controller：點了都會結束這次旅程，之後要親手開關一次門才會再出發。其他人點當站的門被拒，看到「這座艙已有旅程進行中」；其他人按當站的 Controller，看到「艙體的量子通道已開啟，這座艙維持封鎖。」。
- 收尾：全員過膜，或約 60 秒到期。沒過膜的人留在當站，收到「量子通道已關閉。」；當站的門變成一般開門。之後要從當站再出發，要有人親手把門打開、再關上一次（同 M7）。
- 過膜的傳送失敗時，看到「傳送失敗，你仍在投影艙。」，人留在當站。

**留在這裡**

- 大家回到當站、當站的門打開，看到「量子態塌縮。」，不會到別的宇宙；條件齊了，關上門就能再出發。

**回家**

- 任一站點回家門，回到 A 的同一個座標，看到「已回到原本世界。」；A 的方塊與容器不會被改動。其餘同上方「M7 正規回程」。

**原艙被拆除之後**

- A 被拆除後，這座艙所有的投影艙都不能再出發：比較器 0，全員條件齊了、親手關門時看到「原艙已拆除，這座投影艙不能再出發。」。
- 已經選了一般門的旅程照常走完。還在走廊、沒選門的：點回家門看到「原艙已拆除或身分不符，無法回程。」，一般門照常可以選。已經選了回家門的回程會停止（同 M7）。旅程結束後，新到的投影艙也一樣不能出發。
- 「無法確認這座投影艙的身分，不能出發。」：當站本身認不出，或伺服器讀不到、對不上原艙的紀錄（比較器 0）。

**投影艙第一次出現（會壓死人，沒有預警）**

- 一座艙的投影第一次在某個宇宙出現的那一刻，站在艙體範圍（7×7×7）裡的玩家都會死亡，不分模式，創造與旁觀也一樣，不死圖騰也擋不住；死亡訊息是「…被憑空出現的投影艙壓死了」。從原艙出發與從投影艙出發都一樣；只貼著外殼外側的人不受影響。
- 沒有任何預警；出現的那一刻，艙體外側冒出青白色粒子（32 格內看得到），沒有音效。
- 死者的物品照一般死亡掉落，掉在投影艙裡面，門開著，可以走進去撿回（旁觀者照原版不掉背包，重生後物品還在身上；開著 `keepInventory` 時照原版）。
- 範圍內原本的生物、地上的物品、經驗球、載具與裡面的東西、畫、展示框、盔甲座等都直接消失，拿不回來。
- 只有第一次出現會這樣；之後再到同一個宇宙只補外殼，有人站著就等他離開。
- 避開的方法：在平行宇宙裡，不要停在任何一座量子艙在主世界的同一個座標上。知道艙位置的人可以讓投影出現在別人站的地方，關掉 PvP 也擋不住；伺服器 log 會記下艙、選門者與死者。

**存檔與降版**

- 存檔裡還有從投影艙出發、還沒結束的旅程（包括還在走廊沒選門的，以及「留在這裡」還沒收尾的）時，不能用 M7 版開：M7 版讀到這種旅程紀錄，會整份拒絕載入（fail closed）。這些旅程全部結束之後才可以；選了回家門的旅程不受影響。一般門旅程永久封存之後，紀錄一直留著，這份存檔就不能再用 M7 版開（見下方「給管理員」）。升級前先備份整個世界。
- 往「已去過的宇宙」「新的宇宙」與回家的旅程，收尾後在世界的 `data/quantumchamber_home_receipts/` 留一個收據檔；「留在這裡」與還沒選門就回當站的不留（M5 從原艙出發的旅程本來就沒有收據）。

**給管理員**

- 一般門旅程永久封存（目的地已有別座艙的投影、選中的已知宇宙已不能去、當站的紀錄錯配或損壞、傳送無法復原）之後，這趟紀錄一直留著，A 和同艙所有投影艙都不能再出發；伺服器記一則附解除方法的 ERROR。解除方法同上方 M5 節：把 A 停用（雙手空手蹲下右鍵 Controller）並斷電，之後以創造模式拆掉 A 的 Controller。拆掉 A 之後，這座艙所有的投影艙都會變成上面的「不能再出發」。
- 通道剛好到期的那一刻，若當站的紀錄已永久失效，這趟會改成封存；已經走到下一個宇宙的人也會看到「量子通道無法開啟，已封存。」（觸發條件很窄）。

**已知限制（玩家較可能碰到的；完整清單見 [M8 實作紀錄](docs/implementation-notes/2026-12-06-m8-continuous-travel.md)「M8 已知限制與技術債」表）**

- 走得很遠之後不再出現新的一般門：存檔的旅程紀錄用到 16 MiB 就停止（全是「新的宇宙」時約 3900 筆；同一存檔同時有其他旅程時更少），回家門與已經出現的門照常。規格寫的 4096 筆上限在這種走廊碰不到。
- 候選資料檔遺失或損壞時，投影艙不能出發，也就走不到回家門（M7 時可以回家）；重啟不會恢復，要還原存檔備份。
- 出發條件都齊、卻在最後被拒時（例如上一點，或走廊容量用完），沒有提示，比較器停在 7，看起來像正在出發；伺服器每秒重試一次，同一原因的 WARN 只記一次。
- Windows 偶發的寫入被拒之後、下一次存檔之前，走到換頁點的整組人會被送回當站，不遺失物品，之後可以再出發。

**驗證**

- 只以 Windows 驗證（Ubuntu CI 照跑但不採計）。最終 code pin `531cf14`：本機完整回歸 `run-all-63cb81bd…`（2 時 22 分）自然 `END ALL exit=0`；同 SHA CI run 48323375571（`531cf14`）attempt 1 的 12 個 job 全 success。人工 smoke（2026-12-09）：單人開發 client，以及以 release JAR（SHA-256 `6E5A6DEE499933BFD5FB29854AECBF9DD4319CF2805723E02A54B1B5CF246AE7`）開的 dedicated 伺服器加兩個開發 client；H05 修正之後在開發 client 重驗。

## M1.2 基礎與歷史驗證

已實作 7×7×7 Chamber、25 格整面 Bulkhead、Controller 右鍵整面門控、QuantumState 藥水、Origin registry 持久化，以及依實際紅石電位協調的原艙保護與自動 `ARMED`。Comparator 狀態為 `INVALID=0`、`IDLE=3`、`READY=7`、`ARMED=11`。

2026-09-17 初次 M1.2 非快取 `clean build runGameTest --rerun-tasks` 通過 111 個 JUnit（含 13 個 Windows 啟動腳本測試）與 52 個 Fabric GameTests，零失敗、零跳過。當時四次獨立 Java 程序驗證供電→OFF→重供電→拆除，另有不含 testmod 的 dedicated Done→stop 與 release JAR／common-server 邊界證據。損壞 schema 會被健康 guard 拒絕；原生 launcher 可能仍回傳 0，故以明確例外、沒有正常 tick、原資料雜湊不變及外部驗證器非零共同判定，不能只看 Done 或 Java 退出碼。

同日最終修正後，再以全新隔離 fixture 完整重跑上述建置，通過 112 個 JUnit 與 56 個 GameTests，零失敗、零跳過。新增原生反例涵蓋：已保存 OFF 在載入協調前仍受保護（普通拆除與創造模式攻擊均拒絕）、控制器已 FULL 但紅石輸入鄰區未 FULL 時不強載且保留重試，以及損壞 gzip／NBT／底層讀取失敗時拒絕啟動並保留資料。完整證據與人工待驗界線見 [M1.2 驗證紀錄](docs/implementation-notes/m1.2-powered-origin.md)。

新建艙體未供電時不註冊；有效空艙即使開門，也能先由外部供電取得 UUID 與保護。進艙、關門並補齊全員 QuantumState 後，持續高電位會自動進入 `ARMED`，不用再按一次拉桿。Controller 普通右鍵開關門；雙手空手蹲下右鍵切換管理用 `Enabled`，它與供電分開。斷電確認安全返還後才進入 `OFF`、輸出 0 並解除原艙保護，但 UUID 與碰撞占位保留；重新供電沿用 UUID。只有 `OFF` 的 Controller 真正成功移除後，才清除紀錄及全部索引，外殼不自動刪除；`Enabled=true` 也可在 OFF 拆除。schema1 可讀為保守的 `UNKNOWN`，schema2 保存獨立供電狀態。

上述 M1.2 歷史驗證當時使用 `NONE`／`ARMED_ONLY` adapter；目前功能分支已由 M2 真 session 接替。自動測試與歷史 client runtime 不代表本版 GUI 驗收；啟動腳本測試在 Linux CI 明確 skip。玩家 checkpoint 的原生 HANDLE 後端目前只對已驗的 Windows 本機 NTFS 條件提供成功證據。非 Windows，或 Windows 上 playerdata 不在本機固定 NTFS（UNC／網路磁碟機、非 NTFS、卸除式磁碟，或路徑上有 junction 等 reparse point，例如部分雲端同步資料夾）時，`start()` 會在任何預留、效果或玩家移動之前拒絕入場：原艙停在 READY（比較器 7），同一原因只記一次 WARN，恢復時記 INFO。這是受控拒絕，不是成功恢復。已知殘留：預檢只檢查目錄鏈，玩家 `.dat` 本身是 reparse／hardlink 或超過 64 MiB 時，仍要到入場後的 checkpoint 才會發現。

量子艙門現為紫色面板，腔室控制器現為青色識別板與正面核心；兩者保留基岩底層／外框，使用一般模型與原生材質，不新增 renderer 或光源。方塊 ID 不變，既有艙體不需拆掉重建。

## 鎖定版本

- Minecraft 1.21
- Java 21
- Gradle Wrapper 8.8
- Fabric Loom 1.7.4
- Fabric Loader 0.17.2
- Fabric API 0.102.0+1.21
- Yarn 1.21+build.9

## 前置條件

請安裝 Java 21，並從專案根目錄使用隨附的 Gradle Wrapper。不要以全域安裝的 Gradle 取代 Wrapper。

## 建置與開發啟動

Windows 可在檔案總管雙擊專案根目錄的 [start-client.bat](start-client.bat)，或在 PowerShell 執行 `./start-client.bat`。腳本使用 Java 21，固定載入同一工作區的 Fabric 開發客戶端；失敗會保留錯誤與原始退出碼。

功能分支 `feature/m1-chamber`（M1–M4）的人工驗收已於 2026-09-30 記錄，同日以 `--ff-only` 合併 main 並建立 tag `m1-m4`；實際合併與 tag 狀態以 `main`／tag 為準。本機從主 checkout 啟動。原 `.worktrees\m1-chamber` 的 `run/`（含世界）曾備份在 repo 外的 `C:\Users\Ben\Documents\QC-m1-m4-worktree-backup-20261001\`，該備份已於 2026-12-10 依使用者指示刪除。另一台電腦直接 checkout `feature/m1-chamber` 時，在該 clone 根目錄執行即可。舊客戶端不會熱載入程式修改，請先正常儲存並退出，勿同時開同一世界。

Windows PowerShell：

```powershell
.\gradlew.bat clean build
.\gradlew.bat runClient
.\gradlew.bat runServer
.\gradlew.bat runGameTest
```

`runClient` 使用隔離的 `run/client-base` 開發目錄；`runServer` 使用隔離的 `run/server` 目錄。首次 dedicated server 啟動會要求操作者在 `run/server/eula.txt` 明確接受 Minecraft EULA；在接受前不應啟動伺服器世界。

**`runServer` 注意**：本工作區的 `run/server/server.properties` 目前是 `level-name=m1-smoke`。`m1-smoke` 是 M1 dedicated 重啟證據，也是人工驗收 B-4 唯一的 schema1 世界；用本 build 直接執行 `runServer` 開一次，就會把它的 Chamber registry 改寫成 schema2。要開 dedicated server，先依 [M1–M4 人工驗收清單](docs/manual-acceptance/2026-09-24-m1-m4-manual-acceptance.md) 2.1 備份，並依 2.3 改用其他世界（停機時暫改 `level-name`，啟動時帶 `--world`）。

選用手持火把動態照明可執行 `start-client.bat light`，使用獨立的 `run/client-light` 與固定版本、SHA512 核對的 LambDynamicLights。預設 client-base、server、GameTest 與 release JAR 不安裝或內嵌它。不同 profile 不共用存檔；需要搬移時請先退出遊戲、自行備份再複製，腳本不會自動搬移玩家世界。光影與 shader 相容性已於 2026-09-30 在 `run/client-render` 以 Sodium 0.6.13、Iris 1.8.8 與 Complementary Reimagined r5.9.3（RTX 4090）人工驗收（清單 B-2）；手持火把照明依使用者 2026-09-24 的回報採計（清單 D 段 M2-8）。

`runGameTest` 使用 `run/gametest`，報告位於 `build/gametest-results.xml`；單獨 `clean build` 不包含此工作。M2 CI 與本機完整 gate 另明確執行 GameTests，不能把建置成功當成遊戲測試已跑。重現步驟與人工待驗見下方紀錄。

## 設計與執行紀錄

- [M5 binding spec](docs/superpowers/specs/2026-10-01-m5-collapse-passage-design.md)
- [M5 實作與驗證紀錄](docs/implementation-notes/2026-10-01-m5-collapse-passage.md)
- [M5 相容性與實測範圍](docs/implementation-notes/compatibility.md)
- [M5 人工 smoke 清單（待驗）](docs/manual-acceptance/2026-10-01-m5-manual-smoke.md)

- [設計規格](docs/quantum_superposition_chamber_design.md)
- [M0 Bootstrap 計畫](docs/plans/2026-09-15-m0-bootstrap.md)
- [M0 實作與驗證紀錄](docs/implementation-notes/m0-bootstrap.md)
- [M1 Chamber Foundation 計畫](docs/plans/2026-09-15-m1-chamber.md)
- [M1 實作與驗證紀錄](docs/implementation-notes/m1-chamber.md)
- [M1 逐步施工與玩家驗證指引](docs/implementation-notes/m1-player-build-verification.md)
- [M1 可放大施工格線圖](docs/images/m1-chamber-build-guide.svg)
- [M1.1 核准契約](docs/implementation-notes/m1.1-contract.md)
- [M1.1 紅石提交與 Origin 維護計畫](docs/plans/2026-09-17-m1.1-origin-maintenance.md)
- [M1.1 實作、基線限制與驗證紀錄](docs/implementation-notes/m1.1-origin-maintenance.md)
- [M1.2 供電原艙計畫](docs/plans/2026-09-17-m1.2-powered-origin.md)
- [M1.2 自動證據、重啟與人工待驗](docs/implementation-notes/m1.2-powered-origin.md)
- [M2 供電走廊計畫](docs/plans/2026-09-17-m2-powered-corridor.md)
- [M2 單人操作、持久化與人工待驗](docs/implementation-notes/m2-corridor.md)
- [M2 當時修訂狀態與 M3 交接（歷史）](docs/implementation-notes/2026-09-18-m2-revision-status.md)
- [M3 動態 Universe 基底設計](docs/superpowers/specs/2026-09-19-m3-dynamic-universe-foundation-design.md)
- [M3 runtime-dimension 可行性探查](docs/implementation-notes/2026-09-19-m3-runtime-dimension-feasibility.md)
- [M3-A 動態 Universe backend 計畫](docs/superpowers/plans/2026-09-19-m3a-dynamic-universe-backend.md)
- [M3-A 實作與證據](docs/implementation-notes/2026-09-19-m3a-dynamic-universe-backend.md)
- [M3-B server-side transfer readiness 計畫](docs/superpowers/plans/2026-09-19-m3b-server-transfer-readiness.md)
- [M3-B 實作與證據](docs/implementation-notes/2026-09-19-m3b-server-transfer-readiness.md)
- [M4 候選門設計規格](docs/superpowers/specs/2026-09-21-m4-candidate-doors-design.md)
- [M4 候選門計畫](docs/superpowers/plans/2026-09-21-m4-candidate-doors.md)
- [M4 候選門權威、驗證證據與 M5 交接](docs/implementation-notes/2026-09-21-m4-candidate-doors.md)
- [M1–M4 整分支 final review 與整合修正紀錄](docs/implementation-notes/2026-09-29-m1-m4-integration-review.md)
- [M1–M4 人工驗收清單](docs/manual-acceptance/2026-09-24-m1-m4-manual-acceptance.md)

## 授權

No license has been granted for this repository. All rights are reserved unless a license is added later.
