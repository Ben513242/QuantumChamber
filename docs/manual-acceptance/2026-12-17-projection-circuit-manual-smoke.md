# 投影艙電路人工 smoke 清單（複製紅石電路、A 沒電時投影艙不能出發）

- 依據：本任務 spec 8.2。使用者 2026-12-17 回答「現在沒人給你操作」，controller 讀成「交給 Claude 代操作」（原文在 note 的「F1 裁示」節）。
- 環境：本工作樹的開發 client（`runClient`，使用者名稱 QC_A），單人新建的測試世界（創造模式、允許作弊）。
- 艙用測試資料包 `qct:build`、`qct:build_advanced` 蓋（repo 外 `QC-test-builds\2026-12-17-0e36822\quantumchamber_test_datapack.zip`），藥水用 `qct:potion`。
- 判定看畫面截圖、actionbar 監看與 `run/client-base/logs/latest.log`；方塊與狀態用唯讀指令（`/execute if block`、`/data get block`）核。
- 驗收者：Claude 代操作（Ben 授權）。

| 項 | 做法 | 預期 | 結果 |
|---|---|---|---|
| S1 | 高階艙：`qct:build_advanced`、`qct:power_on`（拉桿在控制器正上方，夾層裡）。喝藥、關門進走廊，選一扇通往新宇宙的門，走過膜。 | 投影艙一到就有電，不用自己接電：投影艙控制器 `WasPowered` 是 1b；夾層裡控制器正上方有一支打開的拉桿；門前通道的比較器、狀態紅石粉與它們的石頭也在，紅石粉強度不是 0。 | PASS（21:06:17 到達 U-1）。P1＝(0,66,−10)；選 station −1 NEGATIVE（NEW，same_seed_fresh_v1），走過膜後畫面中央「你已進入新的宇宙。」。U-1（維度 `quantumchamber:universe/2ffecd1b-9821-8f32-99a7-20627165b02b/overworld`）：控制器 (0,71,−6) `WasPowered: 1b`（`InstanceKind: "PROJECTION"`、`ChamberState: "IDLE"`）；拉桿 (0,72,−6) `lever[powered=true]` 測試通過；比較器 (0,71,−7)、狀態紅石粉 (0,71,−8)、底下兩塊石頭 (0,70,−7)、(0,70,−8) 都測試通過；紅石粉強度 3（試 0／7／11／15 都失敗）。log 21:05:57「新寫 5 格、原本就是 0 格」。截圖 `210840-QC_A-s1-passage-view3.png`（亮著的比較器、紅石粉、石頭）、`210717-QC_A-s1-passage-f3.png`。 |
| S2 | 接著在投影艙喝藥、關門進走廊，點青色的回家門，走過膜。 | 直接回到原艙。 | PASS（21:10:40）。在投影艙喝藥、對控制器右鍵關門，21:09:45 進走廊；station 1 POSITIVE 的門是青色，F3 `home_marker: true`。點它之後 21:10:27 投影艙的門變成可穿過的膜；走過膜，畫面中央「已回到原本世界。」，聊天欄「QC_A 已完成進度 [平安回家]」；之後讀 (0,71,−6) 是 `InstanceKind: "ORIGIN"`。截圖 `211042-QC_A-s2-home-arrived.png`。 |
| S3 | 從原艙再出發，回到同一個宇宙（投影艙已經在）。在投影艙裡用指令把原艙的拉桿關掉，喝藥、從艙內對控制器右鍵關門。 | 不會進走廊；畫面下方提示「原艙沒有供電，投影艙不能出發。」（原艙沒載入時，會先看到「正在檢查原艙…」）。 | PASS（21:13:18）。從原艙出發，選 station 2 NEGATIVE（EXISTING，通往 U-1）；投影 REPAIR（寫入 0 格），走過膜，聊天欄「QC_A 已完成進度 [似曾相識]」。照做法用指令關原艙拉桿（回應「已變更位於 0, 72, -6 的方塊」；常駐期間讀原艙是 `ChamberState: "INVALID"`、`WasPowered: 0b`）。21:13:17.55 從投影艙內對控制器右鍵關門，21:13:18.030 的 actionbar 監看幀就是「原艙沒有供電，投影艙不能出發。」（前一幀 21:13:17.016 空白），不到 1 秒。沒有看到「正在檢查原艙…」：原艙在 spawn chunk 範圍內（出生點 (−1,66,4)，原艙在 chunk (0,−1)），一直都是載入狀態，不屬於原艙沒載入的情況（推論）。沒有進走廊：21:14:27 起讀到人仍在投影艙 (0.5,66,−3.5)，投影艙控制器 `IDLE`、`CandidateRetryRequiresLow: 1b`，門關著，狀態紅石粉強度 3。截圖 `211318-QC_A-s3-t1.png`、`screens\S3\211318-030-ab.png`。 |
| S4 | 用指令把原艙的拉桿打開，親手開門、再從艙內關門。 | 出發成功，進入走廊。 | PASS（21:15:30）。拉桿改成 `powered=true` 之後原艙是 `IDLE`、`WasPowered: 1b`。從艙內右鍵艙門把門打開（`open=true` 測試通過），再對控制器右鍵關門；log 21:15:30「HOME 入場已 checked ARMING（Entry=B）」，人進入走廊（截圖 `211535-QC_A-s4-corridor.png`）。之後點青色回家門（F3 `home_marker: true`），21:16:12 走過膜回到原艙。 |
| S5 | 7×7×7 艙：`qct:build`，把控制器上方的拉桿換成紅石粉，沿屋頂往西接到本體外。本體外 1 格放羊毛當支撐，上面放紅石粉；本體外 2 格放紅石塊。確認原艙通電之後，出發到新宇宙。 | 投影艙一到就有電；紅石塊與整條紅石粉都在；羊毛那格變成石頭；比較器與狀態紅石粉也在。 | PASS（21:19:17 到達 U-2）。P2＝(45,66,−10)，`qct:build` 之後照做法放 7 格；放下紅石塊時原艙就登記了（log「艙體 ca15cc80… 的外殼轉成自適應合金」）。沒有用 `power_on`，也不需要補救：原艙控制器 `WasPowered: 1b`、狀態紅石粉強度 3、控制器上方那格紅石粉強度 11。出發選 station 3 NEGATIVE（NEW，same_seed_fresh_v1），log 21:19:03「新寫 11 格、原本就是 0 格」，投影 FIRST_WRITE 265 格。U-2（`quantumchamber:universe/b49f2d91-b3f7-89ef-960d-1ee2bae4f201/overworld`）：紅石塊 (40,72,−8)、紅石粉 (41～45,72,−8) 五格、(41,71,−8) 是 `minecraft:stone` 都測試通過（`white_wool` 測試失敗）；比較器 (45,71,−9)、狀態紅石粉 (45,71,−10)（強度 3）、底下兩塊石頭都通過；控制器 `WasPowered: 1b`（PROJECTION、IDLE）。截圖 `211958-QC_A-s5-proj-roof.png`（原艙對照 `211726-QC_A-s5-origin-roof.png`）。之後點回家門，21:21:10 回到原艙。 |
| S6 | 檢查 client log。 | 本 mod 沒有 ERROR；沒有「投影艙複製紅石電路沒有完成」的 WARN；每次投影第一次出現，各有一則 INFO「投影艙複製了出發艙的紅石電路…新寫 N 格、原本就是 M 格」。 | PASS。存檔回標題、離開遊戲，21:21:42 Stopping，Gradle `BUILD SUCCESSFUL`。log 668 行：本 mod（`quantumchamber`）ERROR 0、WARN 0（`UniverseLifecycleService` 6 則也都是 INFO）；整份 log 只有 3 則原版 WARN（goat horn 的 Missing sound 兩則、shader Sampler2 一則），ERROR 0、exception 0。沒有「投影艙複製紅石電路沒有完成」。「投影艙複製了出發艙的紅石電路」INFO 恰兩則：21:05:57（S1，chamber `bdf0a677`，新寫 5 格、原本就是 0 格）、21:19:03（S5，chamber `ca15cc80`，新寫 11 格、原本就是 0 格）；S3 那趟是 REPAIR（寫入 0 格），沒有這則。 |

## 本輪實際操作

2026-12-17 20:54～21:22，Claude 代操作（Ben 授權）。工作樹 `projection-circuit`，HEAD `940a817`（工作樹只有文件未提交），使用者名稱 QC_A，新建世界 `Circuit-smoke`（創造模式、允許作弊）。開始前核過 Windows Update 沒有待重開機。
- 準備：新建 `run\client-base`，複製工具夾的 `options.txt`。測試包 ZIP（SHA-256 和 README 相同）放進世界的 `datapacks\`，`/reload` 後看到「[量子艙測試] 資料包已載入（QuantumChamber 1.0.0）…」。出生點就是平原（`/locate` 距離 0）。用 `/fill` 把 x −10～55、z −16～8 整平：y 62～64 泥土、y 65 草地、y 66～80 清空。再 `/kill @e[type=!minecraft:player]`（清掉 206 個掉落物與動物），`/time set day`，`doDaylightCycle`、`doMobSpawning`、`doWeatherCycle` 設為 false，`/weather clear`。
- 座標：P1＝(0,66,−10)（高階艙，chamber `bdf0a677`）；P2＝(45,66,−10)（7×7×7，chamber `ca15cc80`）。U-1＝`2ffecd1b-9821-8f32-99a7-20627165b02b`，U-2＝`b49f2d91-b3f7-89ef-960d-1ee2bae4f201`，兩個都是 same_seed_fresh_v1。
- 選門：用工具夾的 `qc-journal.ps1`、`qcj.py` 讀 sessions 存檔，列出候選門；選完再讀一次，核對 SELECTION：S1 是 station −1 NEGATIVE（NEW），S3 是 station 2 NEGATIVE（EXISTING），S5 是 station 3 NEGATIVE（NEW）。回家門都是 station 1 POSITIVE（F3 `home_marker: true`）。走廊內只用 `aim` 轉視角、走路，沒有 `/tp`。
- 證據：repo 外 `QC-acceptance-evidence\2026-12-17-circuit\`。`screens\` 有 72 張截圖；`screens\S3\` 有 ab-watch 的 60 幀 actionbar、12 張全畫面與 `ab-watch.csv`；另有 `gradle-runClient.log`，以及 client 結束後複製的 `latest.log`。
- 偏差：
  - 建世界時跳出「實驗性功能」確認畫面，等進世界的迴圈沒有料到這個畫面。從按「建立新的世界」到發現，隔了約 3.5 分鐘（20:55:4x～20:59:02），這段還沒進世界。確認後 20:59:18 進世界，20:59:21 接手（3 秒）。
  - 第一次 `/reload` 沒送出：注音輸入法卡在中文模式，按 Shift 切不回來，改用工具的 `imeoff` 才打開聊天欄。
  - 補了夜視（無限時間）。藥水都用測試用 10 分鐘的那種（第 5 格），每趟出發前補喝一次；S3 投影艙被拒那次沒有補喝，當時藥效還有 9933 tick。
  - S1 走過膜時多走了一點，在 U-1 的門前通道往下掉 1 格（站在 y 65）。
  - 截 S1 門前通道與 S5 屋頂電路時，創造模式雙擊空白鍵沒有切成飛行。改成 `/effect give @s minecraft:slow_falling` 加 `/tp` 到半空，然後馬上截圖，共 3 次，都在走廊外。
  - S3 多下了一個唯讀指令讀原艙狀態：在常駐期間執行 `/execute in minecraft:overworld run data get block 0 71 -6`。
  - P1 原艙在 spawn chunk 範圍內，S3 時一直是載入狀態，所以沒有走到「正在檢查原艙…」這條路；原艙沒載入的情況，這一輪沒有實測。
- 沒有發現 bug。
- controller 抽看兩張截圖，都和回報一致：
  - S3 actionbar 幀 `screens\S3\211318-030-ab.png` 是「原艙沒有供電，投影艙不能出發。」；
  - S5 投影艙屋頂 `211958-QC_A-s5-proj-roof.png`：紅石塊、整條紅石粉都在，原本放羊毛那格是石頭。
- 收尾：存檔並回到標題畫面，再離開遊戲，client 正常結束（`BUILD SUCCESSFUL`）。世界 `Circuit-smoke` 保留，玩家停在原版主世界 P2 那座 7×7×7 原艙的門外 (46.45, 66, −10.42)。
