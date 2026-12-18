# 世界觀文字人工 smoke 清單（手冊序章兩頁）

- 依據：世界觀文字 spec 第 5 節。使用者 2026-12-18 20:4x 選「Claude 代操作（建議）」（原文在 note「版本、重型 CI 與 smoke 的裁示」節）。
- 環境：本工作樹的開發 client（`runClient`，使用者名稱 QC_A），新建單人測試世界（創造模式、允許作弊）。
- 判定：看畫面截圖與 `run/client-base/logs/latest.log`。
- 驗收者：Claude 代操作（Ben 授權）。

| 項 | 做法 | 預期 | 結果 |
|---|---|---|---|
| W1 | 新世界裡 `/give @s quantumchamber:adaptive_alloy 1`，拿到手冊後右鍵翻開。 | 手冊共 10 頁（翻到最後顯示「第 10 頁/共 10 頁」）。第 1 頁開頭是「序章：借用「薛丁格的貓」……」，第 2 頁開頭是「只靠盒子還不夠……」，第 3 頁是原本的「量子艙：……」。兩頁序章的字都在頁面內，沒有被截掉。 | PASS（21:27:33～21:28:29）。`/give` 之後 log `[CHAT]`「已將 1 個 [自適應合金] 給予 QC_A」，右上角跳出「進度達成！ 量子艙入門」，快捷欄第 2 格多一本書，手持名稱「量子艙手冊」。右鍵翻開：<br>第 1 頁「第 1 頁/共 10 頁」，開頭「序章：借用「薛丁格的貓」」，共 9 行，最後一行是「進行中時，挖不動也炸不掉」加單獨一行的「。」，和 `zh_tw.json` 的 `prologue.1` 全文一致，字都在頁面內。<br>第 2 頁開頭「只靠盒子還不夠，旅行者要」，共 10 行，最後一行「管那裡的舊投影艙。」，和 `prologue.2` 全文一致，字都在頁面內。<br>第 3 頁開頭「量子艙：量子艙能帶你到平」（原本的第 1 頁）。<br>第 4～10 頁依序是原本的蓋艙、供電、出發、回家、查看狀態、高階艙、注意；最後一頁「第 10 頁/共 10 頁」，再按下一頁仍停在第 10 頁。<br>截圖 `212743-QC_A-w1-zh-p1.png`、`212802-QC_A-w1-zh-p2.png`、`212815-QC_A-w1-zh-p3.png`（三張各有 2 倍放大裁切 `-crop2x`）、`212824-QC_A-w1-zh-p4.png`～`212829-QC_A-w1-zh-p10-again.png`（第 4～10 頁合成一張 `212829-QC_A-w1-zh-p4-p10-montage.png`）、`212734-QC_A-w1-give.png`。 |
| W2 | 語言切成 English (US)，再翻前三頁；看完切回繁體中文（台灣）。 | 第 1 頁開頭「Prologue: like Schrödinger's cat……」，第 2 頁開頭「Travelers also need a Potion of Quantum State……」，第 3 頁是「Quantum Chamber: ……」；兩頁序章的字都在頁面內（英文各約 13 行，貼著上限）。 | PASS（21:28:46～21:31:41）。Esc → 選項 → 語言 → 捲到 English (US) → 完成，每一步都先截圖再點。切換後回到遊戲，右鍵同一本手冊：<br>第 1 頁「Page 1 of 10」，開頭「Prologue: like」「Schrödinger's cat,」（ö 正常顯示），共 13 行，最後一行「mined or blown up.」，和 `en_us.json` 的 `prologue.1` 全文一致，字都在頁面內。<br>第 2 頁開頭「Travelers also need a」「Potion of Quantum」，共 13 行，最後一行「the old projection.」，和 `prologue.2` 全文一致，字都在頁面內。<br>第 3 頁開頭「Quantum Chamber: it」。<br>另外也翻完第 4～10 頁，最後一頁「Page 10 of 10」，再按下一頁仍停在第 10 頁。<br>看完照同樣路徑切回「繁體中文（台灣）」，選單回到中文；收尾時 `options.txt` 是 `lang:zh_tw`。<br>截圖 `213012-QC_A-w2-en-p1.png`、`213022-QC_A-w2-en-p2.png`、`213033-QC_A-w2-en-p3.png`（三張各有 `-crop2x`）、`213049-QC_A-w2-en-p4-p10-montage.png`；切換過程 `212846-QC_A-w2-pause.png`～`212956-QC_A-w2-after-done.png`、`213057-QC_A-w2-back-pause.png`～`213141-QC_A-w2-back-done.png`。 |
| W3 | 存檔回標題、離開遊戲，看 client log。 | 本 mod 沒有 ERROR、沒有 WARN；沒有 exception。 | PASS。21:31:55 存檔並回到標題畫面，21:32:05 離開遊戲（`Stopping!`），Gradle `BUILD SUCCESSFUL in 6m 53s`（exit 0）。`latest.log` 194 行：本 mod（`quantumchamber` 7 則、`UniverseLifecycleService` 2 則）全是 INFO，ERROR 0、WARN 0；整份 log ERROR 0、exception 0。WARN 9 則都是原版：goat horn 的 Missing sound 兩種、shader Sampler2 一種，各 3 次（啟動一次，兩次切換語言各重新載入一次資源）。Gradle 輸出也沒有 exception。截圖 `213148-QC_A-w3-pause-zh.png`、`213159-QC_A-w3-title.png`。 |

## 本輪實際操作

2026-12-18 21:25～21:32，Claude 代操作（Ben 授權）。第一次送輸入前 21:24:57 核過時間，也核過 Windows Update 沒有待重開機。工作樹 `worldview-text`，HEAD `c961fa65`（工作樹只有本清單未提交），使用者名稱 QC_A，新建世界 `Worldview-smoke`（創造模式、允許作弊），出生點 (54.5,83,−124.5)。
- 準備：`run\client-base` 只有派工備好的 `options.txt`，沒有其他存檔，所以「單人遊戲」直接進入建立世界畫面，沒有經過世界清單。沒有用測試資料包，也沒有整地。
- 證據：repo 外 `QC-acceptance-evidence\2026-12-18-worldview\`，共 65 個檔：`screens\` 62 張（含 6 張 2 倍放大裁切、2 張第 4～10 頁合成圖），另有 `gradle-runClient.log`、`gradle-start.txt`（啟動與結束時間、HEAD、exit code），以及 client 結束後複製的 `latest.log`。
- 偏差：
  - 第一張標題畫面截圖（`212539-QC_A-title.png`）中央被工作列硬體監看工具的浮動面板蓋住：滑鼠游標停在工作列上，觸發了它的懸停面板。把游標移進遊戲視窗後面板消失，之後的截圖都沒有被遮住。沒有動那個工具的設定。
  - 建世界時照預期跳出「實驗性功能」確認畫面，截圖看到後按「是」；21:27:04 進世界，21:27:11 接手（7 秒）。
  - 進世界後第一次送 `/give` 時聊天欄沒有打開，指令沒有送出（log 沒有對應的 `[CHAT]`，背包也是空的）。用工具的 `imeoff` 之後再按 T，聊天欄打開，21:27:33 重送成功。
  - W2 多翻了英文第 4～10 頁（清單只要求前三頁）。
  - 沒有失焦停下，也沒有出現原因不明的視角改變或方塊破壞。
- 觀察（不影響判定）：
  - 中文序章第 1 頁最後的「。」自成一行；兩頁都有「，」「：」「；」落在行首。這是原版書本換行不做避頭點的結果，和原本 8 頁的情形相同。
  - 剛切成英文時，「選項」畫面的標題顯示成「Op...」：標題的寬度是切換前用中文算的，回到暫停選單再進去就正常顯示「Options」。這是原版的畫面行為，不是本 mod 的文字。
- 沒有發現 bug。
- 收尾：存檔並回到標題畫面，再離開遊戲，client 正常結束（`BUILD SUCCESSFUL`）。世界 `Worldview-smoke` 保留；玩家身上有 1 塊自適應合金與量子艙手冊。`options.txt` 是 `lang:zh_tw`。
- controller 抽看兩張截圖，都和回報一致：
  - `212743-QC_A-w1-zh-p1.png`：「第 1 頁/共 10 頁」，序章第 1 頁 9 行，字都在頁內；
  - `213022-QC_A-w2-en-p2.png`：「Page 2 of 10」，序章第 2 頁 13 行，最後一行「the old projection.」，字都在頁內。
