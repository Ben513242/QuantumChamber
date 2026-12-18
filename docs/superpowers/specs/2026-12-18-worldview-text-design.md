# 世界觀文字：README 世界觀一節＋手冊序章（spec）

- 狀態：v1.0（2026-12-18）。v0.2 的字句經使用者確認（README 一節與手冊序章兩題都選「可以，照這版（建議）」，原文在 note「spec 確認」節），定為 v1.0。
  - v0.1 經一席真實性審查（sonnet）：0 Critical、4 Important、5 Minor，v0.2 全數處理。重點是拿掉遊戲做不到的「抵銷信號」，補上「挖不動」的條件、「進走廊」要先供電，以及「接管」要等新艙抽到舊艙去過的宇宙。
- 依據：使用者 2026-12-18 的世界觀筆記 `docs/worldview/2026-12-18-user-worldview-notes.md`。任務範圍的三題裁示原文在 note `docs/implementation-notes/2026-12-18-worldview-text.md` 的 Step0。
- 小任務：spec 內含實作與驗證，不另寫 plan（controller 的決定）。

## 1. 範圍（使用者裁示）

- 只寫世界觀文字，**不改名**：沿用量子艙、量子態藥水、量子走廊、自適應合金、投影艙。
- **只寫已經做到的**：偏移度、獨立門廊、盒子自動重生、被搬走一律不寫。
- 不改玩法、不改存檔、不改任何程式邏輯。

## 2. 交付

1. **README**：在開頭的英文摘要之後、「## 下載與安裝」之前，新增「## 世界觀」一節（全文見附錄 A）。
2. **手冊序章**：《量子艙手冊》最前面加兩頁序章（全文見附錄 B），原本 8 頁順延，共 10 頁。
   - 新 key：`book.quantumchamber.manual.prologue.1`、`book.quantumchamber.manual.prologue.2`，zh_tw 與 en_us 在同一個 commit 加。
   - 戰利品表 `data/quantumchamber/loot_table/guide/manual.json` 的 `pages` 最前面加這兩個 translate。
3. **README 的 G1 節**：「手冊共 8 頁」改成 10 頁，並提到最前面兩頁是序章（目前在 README 約 :669）。
4. **CHANGELOG**：新增一段。版本號與要不要發行，做完再問使用者。

## 3. 每句對應的現行機制（只寫已經做到的）

| 文字 | 現行機制 | 出處 |
|---|---|---|
| 盒子把人和外界隔開，人同時處在許多種可能，打得開通往不同現實的門 | 世界觀比喻，對應「進艙關門進入走廊、選門」 | README 快速上手第 5、6 步 |
| 外層的自適應合金擋得住外界的破壞：艙有電或旅程進行中時，挖不動，爆炸也炸不掉 | 有電、旅程進行中挖不動；凋零、終界龍破壞不了，爆炸也炸不動。斷電、沒在使用中的原艙可以用鐵鎬挖 | README M9 節「挖得動／挖不動」（:361-362、:368） |
| 艙要有電；全員帶著藥效進艙、從艙內關上門，就會進入一條量子走廊 | 外部供電、全員入艙、全員量子態、從艙內關門才進走廊（人被送進走廊世界，艙本身不變） | README 快速上手第 4、5 步、M2 節 |
| 走廊兩側的門大多是已存在的平行宇宙或全新的宇宙，也有少數的門哪裡都不去 | 一般門約 5% 留在這裡、約 20% 已去過的宇宙、約 75% 新的宇宙 | README M8 節（:215、:236） |
| 選好門先回到艙內；通往別的宇宙時門口變成量子膜，可以穿過時走出去，到同一個座標 | 「留在這裡」的門只讓當站的門打開，不出現量子膜；其他是量子膜，比較器 15 時可穿過 | README 快速上手第 6 步、M5 節、M8 節（:236） |
| 到了另一個宇宙，身後出現投影艙，可以回家或繼續 | 投影艙 | README 快速上手第 6、7 步 |
| 原艙拆掉後投影艙不能出發；在原位、同一朝向重蓋，之後新艙抽到舊艙去過的宇宙時，會接管那裡的舊投影艙 | Dead Chamber 與 M9 原地重建接管：玩家不能指定去哪個宇宙，要新艙抽到才逐座接管；不在原位、原朝向會永久封存 | README M8 節（A 被拆除後）、M9 節「原地重建」（:372、:375）；狀態報告 `advice.dead` |

- 使用者原文的「能抵銷所有來自外界的接觸與信號」：遊戲裡沒有隔絕信號的機制（反而要從外面接紅石供電），所以只保留「擋得住外界的破壞」，「信號」那半句不寫（審查 Important 1）。
- 使用者原文的「封閉的空間會變成一條走廊」：實際是人被送進走廊世界，所以寫成「進入一條量子走廊」（審查 Important 3）。

## 4. 已知限制

- 已經拿到手冊的玩家，舊手冊不會多出序章：書頁存的是 translate key，頁數在拿到的那一刻就固定是 8 頁；各頁文字仍跟著語言檔更新（依原版行為推論，未實測）。要看序章，得由管理員用 `/advancement revoke <玩家> only quantumchamber:guide/basics` 撤回第 1 步，再重新拿合金。README 的 G1 節與 CHANGELOG 寫明這一點。

## 5. 測試與驗證

- `J/status/G1LangTest`：key 清單加兩個序章 key；資料檔 translate 引用數由 17 改成 19。
- `G/G1GuideGameTests`：手冊頁數由 8 改成 10，依序是 `prologue.1`、`prologue.2`、`page.1`～`page.8`。
- 書頁行數：每頁 13 行以內。用 controller 的換行模擬核過（附錄 B 寫了行數）；實作時再模擬一次，寫進報告。
- 驗證：`.\gradlew.bat test`；`gates.ps1 -Mode GameTest -Label <名稱>`（G1GuideGameTests 在 default run）；JAR 檢查（在 pwsh 裡用 `&` 呼叫 `m6-ci-gametest.ps1 -VerifyOnly -Artifacts @(...)`）。
- 審查：一席（字句和本 spec 附錄一致、en 意思和 zh 相同、每頁 13 行以內、沒有寫到未實作的設定）。
- 人工 smoke：只看手冊序章兩頁（中英文）。要不要做、由誰做，先問使用者。

## 附錄 A：README「## 世界觀」全文

```markdown
## 世界觀

借用「薛丁格的貓」：盒子把裡面的人和外界隔開，人就同時處在許多種可能裡，因此打得開通往不同現實的門。

- **盒子**：就是量子艙。外層的自適應合金擋得住外界的破壞：艙有電或旅程進行中時，挖不動，爆炸也炸不掉。
- **藥**：只靠盒子還不夠，旅行者要先喝量子態藥水。艙要有電；全員帶著藥效進艙、從艙內關上門，就會進入一條量子走廊。
- **門**：走廊兩側的門通往數量龐大的現實，大多是已經存在的平行宇宙或全新的宇宙，也有少數的門哪裡都不去。選好一扇門，大家會先回到艙內；通往別的宇宙時，門口會變成量子膜，等它可以穿過再走出去，就到了那個宇宙的同一個座標。
- **投影艙**：到了另一個宇宙，身後同一個位置會出現一座投影艙，可以從它回家，也可以繼續前往下一個宇宙。
- **拆掉之後還能接回**：原艙被拆掉，它的投影艙就不能出發；在原本的位置、同一朝向重蓋一座，之後新艙抽到舊艙去過的宇宙時，會接管那裡的舊投影艙，讓它重新能出發。

玩法的完整規則見下方各節。
```

## 附錄 B：手冊序章（兩頁）

| 頁 | zh_tw | 行數 | en_us | 行數 |
|---|---|---|---|---|
| prologue.1 | 序章：借用「薛丁格的貓」——盒子把人和外界隔開，人就同時處在許多種可能裡，因此打得開通往不同現實的門。量子艙就是這個盒子：外層的自適應合金擋得住外界的破壞，艙有電或旅程進行中時，挖不動也炸不掉。 | 9 | Prologue: like Schrödinger's cat, whoever is sealed in the box exists in many states at once, so they can open doors to other realities. The Quantum Chamber is that box. Its Adaptive Alloy shell holds off harm: while powered or in use, it can't be mined or blown up. | 13 |
| prologue.2 | 只靠盒子還不夠，旅行者要先喝量子態藥水。艙要有電；全員帶著藥效進艙、從艙內關上門，就會進入一條量子走廊，兩側的門通往數量龐大的現實。艙被拆掉也能接回：在原本的位置、同一朝向重蓋一座，之後新艙抽到舊艙去過的宇宙，就會接管那裡的舊投影艙。 | 10 | Travelers also need a Potion of Quantum State. Power the chamber, step in and close the door to enter a corridor of doors to many realities. Torn down? Rebuild it in place, same facing; reaching a world the old one visited, it takes over the old projection. | 13 |

- 行數是 controller 的換行模擬：頁寬 114 px；中文 9 px；英文照原版字寬，在空白處斷行。拿現有 8 頁校準：中文 8 頁和 G1 D1 量的行數完全一樣；英文只有第 2 頁多估 1 行，偏保守。
- 英文受頁寬限制，比中文精簡，但意思相同。
