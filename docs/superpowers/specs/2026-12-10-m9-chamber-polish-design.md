# M9 等待與提示、原地重建、外觀與外殼合金、生存取得：binding spec（v1.4，已採用）

日期：2026-12-10。基準工作樹：`codex/m9-chamber-polish`，從 main `e0e6b3d` 開出；程式與 main `e0e6b3d`／`197a132` 相同（之後的 commit `52ef854`、`8a1929e`、`a47ff6f` 只改文件與驗證腳本）。
狀態：v1.4，2026-12-11 採用（文末「修訂（2026-12-11，使用者第 37～40 題）」節；兩席初審各 C0／I1／M12，修正輪 1 之後窄審規格席 C0／I0／M2、技術席 C0／I0／M1，Minor 已在寫入時修正）。v1.3 於 2026-12-10 採用。兩席審查清零：規格席 v1.2 窄審 Approved with minor（C0／I0／M2，兩項 Minor 已在 v1.3 修正，不送複審），技術席 v1.3 窄審 Approved（C0／I0／M0）。目前沒有任何實作或測試結果；本文的「推論」都是讀碼推得，沒有實跑。
範圍唯一來源：[M9 note](../../implementation-notes/2026-12-10-m9-chamber-polish.md) 的「範圍裁示（2026-12-10）」第 1～29 題原文（第 22～24 題在 note 的「第九次」，25～27 在「第十次」，28、29 在「第十一次」；第 37～40 題在「第十三次」，v1.4 加入）；「範圍摘要」「權限：現況與做法」「沿用 M8 的常駐規則」「不在 M9 範圍」「流程」各節是 controller 的整理與決定。
本文沒有寫到要改的 M2～M8 契約，一律維持原樣；要改的都列在第 15 節。唯讀研究稿是 M9 SDD `research/m9-design-options.md` 與 `research/m9-survival-options.md`（後者以「研究稿二」稱之），本文引用前已逐點核對程式（不一致處見第 16 節 B.10）；研究稿二標 javap 或原版推論的，本文保留標記。程式行號以本工作樹為準，`src/main/java/dev/quantumchamber/` 前綴省略。

變更紀錄：
- v1.0（2026-12-10）：初稿。規格席 C0／I4／M15、技術席 C1／I3／M10，兩席都未過。
- v1.1（2026-12-10，fix1，新起草者）：處理兩席審查的每一項，並納入第 17～29 題與 controller 依研究稿二的決定；fix1 追加納入第 28、29 題與 controller 對 fix1 報告的處置（[Ctl-fix1-20]～[Ctl-fix1-25]）。
- v1.2（2026-12-10，fix2）：處理 v1.1 規格席（C0／I1／M8）與技術席（C0／I1／M5）兩份窄審的每一項，並落實 controller 對 fix2 的六項決定（[Ctl-fix2-1]～[Ctl-fix2-6]，第 16 節 A.30～A.35）。
- v1.3（2026-12-10，fix3）：處理 v1.2 技術席窄審（C0／I1／M2）與規格席窄審（C0／I0／M2）的每一項。技術席 v1.3 窄審 Approved（C0／I0／M0），本版採用（controller 依使用者 2026-12-10 原話「審查清零就採用 spec 寫 plan」）。採用時只改了檔頭的狀態與本筆紀錄。
- v1.3 勘誤（2026-12-10，plan 審查後；使用者第 36 題同意）：文末新增「勘誤（2026-12-10，plan 審查後；使用者第 36 題同意）」節，E-1 改寫 V29 的凋零那一句，第 14 節與 README 的已知限制各加一句。V29、第 14 節與第 12 節的本文不改（不讓既有行號位移），以勘誤節為準。除本筆紀錄與文末新增的勘誤節之外，本文沒有其他改動。
- v1.4（2026-12-11）：依使用者第 37～40 題加外殼依位置裝飾、能量柱、走廊改合金；文末新增「修訂（2026-12-11，使用者第 37～40 題）」節，本文配合改的句子見「v1.4 相對 v1.3 的修改（摘要）」。
- v1.4 勘誤（2026-12-11 23:4x，使用者裁示）：V06 (2)「逾時先」的終態改照現行程式（只有逾時一個終局；玩家同一 tick 的那一下是一般的關門，條件成立就以新 SID 出發）。T10 Step 0 讀碼時發現原字句「一般開門（逾時先）」和現行程式不同；使用者選「照現行程式，改驗收字句（建議）」，T11 的同類情況照同一個選擇處理。原文見 M9 note。本文只改 V06 這一列。
- v1.4 勘誤（2026-12-12 07:3x，使用者裁示）：2.6 加一點「一般門列在提交被拒的退避等待中到期、而當站權威已確定會封存時，這個 tick 不取消、等退避結束封存」；第 14 節加兩點已知限制（退避期間到期而之後必封存、取消寫出結果不明期間）。T11 規格席指出 spec 沒寫這種情況、照字面取消會讓整座艙收不了尾；使用者選「先等封存、這次不逾時（建議）」。原文見 M9 note。
- v1.4 勘誤（2026-12-12，使用者 T15 第 1 題）：文末新增「勘誤（2026-12-12，M9 整分支審查後；使用者 T15 第 1 題）」節：E-2 接管的「要等（TAKEOVER）」在遊戲內推論不可達、是防禦分支（更正 [D-9] 理由與第 14 節「接管要等」）；E-3 [D-29] 同一 instance 收斂成移除是防禦分支；E-4 一般門列的取消不會回 RESTORED。程式與遊戲行為不變；本文不改，衝突時以該節為準。
- v1.4 勘誤（2026-12-13，使用者整合裁示第 4 題）：文末新增「勘誤（2026-12-13，使用者整合裁示第 4 題）」節：E-5～E-10 照實列出整分支規格席指出的六處字句與已核准做法不同步（V01 的常數名、V08 與 V32 的原始碼守門、第 12 節 `ChamberProtectionService.java`「不改」、第 15 節的 `strip=true`、2.5 HOME 表的 ROOT、plan 第 9 節 V17 列的 AST 核對段）。不涉玩法、不是縮小驗收，程式與遊戲行為不變；本文不改，衝突時以該節為準。

### v1.4 相對 v1.3 的修改（摘要）

- **外殼依位置裝飾**（[Q38]）：合金以 `deco`（0～9）與 `facing` 取代 `strip`（合金狀態 2 → 40）；58 個裝飾格（正面：Controller 燈條、門框直燈條、門框燈點；艙內：地板十字與中心、內壁光柱、通風口、格柵、天花板核心），只換上色面的圖，光條類光照 7；寫入沿用外殼轉換（6.1.5、6.1.6），checkpoint 次數不變（文末修訂節 R-2～R-6）。
- **能量柱**（[Q39]）：燈號 3、4 時，原艙與投影艙的 Controller 排程刻（每 20 ticks）在艙心 local (3,2..4,3) 送紫色 `DUST` 粒子，每次至多 12 個；不放方塊（R-8）。
- **走廊改合金**（[Q40]）：走廊頁一般合金、入口艙套用艙的裝飾，門維持單格面板；舊走廊不轉（R-7）。
- **[Q37]**：維持 7×7×7；9×9×9 的外層由玩家自己蓋，列已知限制與選做的 H09（R-1、R-10、R-11）。
- **驗收**：V05、V17～V19、V23～V27、V31 改寫，新增 V33、V34、H09；既有測試的精確替換見 R-13；流程依使用者 2026-12-11 輕量裁示（R-10 末）。
- **本文配合改的句子**：第 0 節 [Qn] 與檔頭 :5 的來源；1.1 的合金、裝飾格、外殼轉換、外觀維護寫入；1.2；1.4；1.5.2 的外殼表與 A10；1.5.3；1.5.5；5.1、5.4、5.5、5.6、5.7；6.1.2、6.1.3、6.1.5、6.1.6；7.3；第 8 節 D-18、D-31、D-33 的 `strip` 字句、D-35、D-38、D-41 標註取代、表末指向 R-15；11.1 的 V05、V17～V19、V23～V27、V31 與新增 V33、V34；11.2 的 H05、H06、H08、G01 與新增 H09；11.3 的 (a)；第 12～15 節的對應列與指向文末新節的列；第 16 節 A.19 的走廊一句。其他句子不改，與文末修訂節衝突時以修訂節為準。
- 審查：規格席初審 C0／I1／M12、技術席初審 C0／I1／M12；修正輪 1 之後窄審規格席 C0／I0／M2、技術席 C0／I0／M1，窄審的 Minor 在寫入時修正。controller 的決定 C-1～C-17、N-1～N-5 照錄於 R-16。逐項處置見 M9 SDD `spec-amend/`。

### v1.3 相對 v1.2 的修改（摘要）

- **接管寫入 WRITE_FAILED 也設 [D-42] 的記號**（技術席 T2-I1）：roll-forward 之後 `current` 已含接管內容，收斂之後同一個 SID 重試時不會再做接管寫入；沒有記號，修復寫 0 格就會不 checkpoint 直接 READY。判準是「接管內容有沒有進了 ledger 的 `current`」：WRITTEN、WRITE_FAILED 設，寫入之前就被拒的不設（4.3 第 4 步、4.4、[D-42]、第 9、14、15 節、V14 (5)）。
- **外殼轉換 (4b) 改用與解除相同的即時條件**（技術席 T2-M1）：實際電位 LOW、已停用、`permanentlySealedOnly`，不讀 registry 記的、可能是旅程開始前留下的 OFF；解除的那一次刷新就轉（6.1.5、1.5.2、[D-33]、B.16、V25）。
- **生存挖掘的新判斷放在非法封包 guard 之後；Controller 的供電鄰域未載入時拒絕、不載入 chunk**（技術席 T2-M2，6.1.7 定義第 6 點、閘門第 2 點、[D-43]）。
- **controller 已採用 [D-42]、[D-43]、[D-44]**：第 8 節與第 16 節 B.20～B.22 註明；A.30～A.35 改為照錄 note 的決定原文（規格席 S2-M1）。A9 結構不完整時的 Controller 字句、1.2 提示來源補 [D-44]（規格席 S2-M2）。
- 逐項處置見 SDD `spec/fix1-report.md` 的「fix3」節。

### v1.2 相對 v1.1 的修改（摘要）

- **原艙狀態表補「A0r 已登記、結構不完整」**（規格席 S-I1）：A0 只留未登記；A0r 有自己的燈號、提示、可挖與補格規則；A9 挖一格仍是 A9（1.5.2）。另補 A9→A8、A9 的提示、「登記被拒」、T6↔T6p 與 T6p→T9（規格席 S-M3）。
- **接管之後一定 checkpoint 才 READY**（技術席 T-I1，[Ctl-fix2-1]）：接管寫入確認時記下「（本艙, 宇宙）接管後還沒 checkpoint」的記憶體記號，兩個呼叫端共用；有記號時修復寫 0 格也要 checkpoint（4.3、4.4、[D-42]、第 9、15 節、V23）。
- **永久封存解除之後的外殼轉換涵蓋 HOME 列與一般門列**（技術席 T-M2，[Ctl-fix2-2]）：條件改成「`permanentlySealedOnly`、OFF」，presence 是 COLLAPSE 或 BUSY 都成立（v1.3 再改成即時條件，見 v1.3 摘要）（6.1.5、1.5.2、[D-33]、B.16、V25）。
- **生存挖掘的 client 端與 server 端一致**（規格席 S-M7，[Ctl-fix2-5]）：核了 Fabric 的 client 處理（fix2 讀 sources jar 與 javap）：client 端回非 PASS 會讓生存模式永遠挖不動。規定 client 分支對非創造模式一律 PASS，server 在挖掘開始與挖完時各判一次（6.1.7、[D-43]、V32、H08）。
- **投影艙與走廊挖不動的提示**（技術席 T-M4，[Ctl-fix2-3]）：不再送「斷電並等旅程結束後才挖得動」，改送新的 `m9.mine_refused_projection`（[D-44]；提示共 15 則）。
- **非原版維度不能放置對所有遊戲模式成立**（規格席 S-M6，[Ctl-fix2-4]）；1.2 的生存挖掘摘要補「未登記的艙與零散方塊也挖得動」。
- **一般門列的 `convergeProjection` 不登記 SUPERSEDED**、接管寫入在 ledger 上限時回 CORRUPT、[D-30] 的判斷在 UNCHANGED 之前（技術席 T-M1）。
- **驗收的確定性**（技術席 T-M3、T-M5）：V17、V19、V26 改成終局狀態斷言，或以 testmod 接點暫停協調器的投影外觀寫入；6.1.6 改「至多一次 checkpoint」；V05 忽略三個屬性；3.3 規定經 Controller 關門的人同一 tick 不收兩則。
- 第 0 節與 11.3 依 note 現況更新（規格席 S-M1、S-M2，[Ctl-fix2-6]）；第 15 節行號與漏列（S-M4）；V27 補永久封存解除之後的生存拆除（S-M5）；來源標註與用詞（S-M8）。
- 逐項處置見 SDD `spec/fix1-report.md` 的「fix2」節。

### v1.1 相對 v1.0 的修改（摘要）

- **新增 1.5「玩家可見狀態機」**（[Q21]）：原艙（含蓋艙、外殼轉換、可挖、拆除）、投影艙（含 Dead Chamber 與被接管的舊外殼）、一趟旅程的狀態、轉移條件，以及每個狀態下的燈號、比較器、門與提示；5.3 的燈號表、第 10 節的提示表與它對齊。
- **新增 6.1「外殼合金與生存取得」**（[Q21]～[Q23]、[Q25]～[Q27]，controller 依研究稿二的決定）：合金方塊 `quantumchamber:adaptive_alloy`（Controller 左右兩格是燈條，[Q28]；投影與原艙同一種合金，[Q29]）、三種方塊生存可挖與掉落、結構判定永久接受基岩與合金、舊原艙（含永久封存解除之後）與舊投影的轉換、生存挖掘的定義與閘門、配方與配方書、走廊維持基岩。原本寫成固定規則的「基岩外殼不變」都改成指向 6.1（7×7×7、門板與 Controller 的位置仍不變）。原第 6 節「權限」改為 6.2，補第 27 題。
- **HOME 列**（回原艙 A）的 PREPARE：依 [Q24] 送等待提示、不設上限、不加結案原因、不改 T4 檔（2.1、2.5、D-28）。規格席 I-1 結案。
- **接管一律不清空艙內、不走 M8 R-1 的第一次出現**（controller 的決定，規格席 I-3＋技術席 M-1）：接管寫入把本艙的紀錄一律寫成 COMPLETE（本艙原有 PENDING 時前進為 COMPLETE），之後只走修復（4.3、D-8 修改）。
- **接管寫入未當場確認**（技術席 C-1）：新增「site 對齊」，每次準備都以已確認的 ledger 對齊同一位置的保護索引，所以重試不會被判成 `PROJECTION_CONFLICT`（4.3、D-25、第 9 節、V14）。接管寫入確認之後重讀 `known`（技術席 I-1，D-26）。
- **外觀維護寫入 A 的方塊**（技術席 I-2）：第 15 節把 M7、M8 與本文「A 的方塊不變」的條款合併成一個例外，排除 `lamp`、`panel` 與外殼材料的轉換和燈條的 `strip`（後兩者只在沒有旅程或永久封存已解除時）；第 13 節逐一列出 `chamberSnapshot` 的使用處與精確替換（controller 的決定）。
- **經 Controller 關門時被拒提示被蓋掉**（技術席 I-3）：`onUse` 先查同一 tick 的被拒原因（3.3、D-27、V09）。
- 開服提醒定為 INFO（規格席 M-10，controller 的決定）；第 16 節 B.1、B.2 與原第 17 節第 1 項改引第 17～19 題原文；第 15 節補 M7 v1.6 E :526、M8 Dead Chamber 定義、M5 COMPLETE 的時序、M8 R-1 與 [Q11] 的優先（規格席 I-4、M-13）。
- 其餘 Minor：見 SDD `spec/fix1-report.md` 的逐項處置表。

## 0. 來源標記

- `[Qn]`：M9 note「範圍裁示（2026-12-10）」第 n 題（1～29 與 37～40；第 22～24 題在 note 的「第九次」，25～27 在「第十次」，28、29 在「第十一次」，37～40 在「第十三次」）。第 22～29 題照錄如下（第 37～40 題照錄於文末「修訂（2026-12-11，使用者第 37～40 題）」節的 R-0）；note 的紀錄與 M9 SDD 的原文檔（`user-m9-ruling-q22／q23／q24／q25-27／q28-29-20261210.json`）逐字相符（v1.1 規格席已核）；兩者不一致時以 note 為準：
  - `[Q22]`（使用者原話，不是選項題）：「原艙外殼可以比造你之前建立的原創方塊，你可以理解盒子外層是一種主動適應的合金，用來抵消外界對內部的任何接觸影響來達到量子疊加」。controller 回覆的讀法（note 照錄）：原艙外殼改成新的原創方塊（主動適應的合金），和門板、Controller 一樣是本 mod 自己的方塊，生存模式拿得到；這取代第 5 題「基岩外殼不變」裡外殼材質的部分；艙的大小 7×7×7、形狀、門板與 Controller 的位置都不變。
  - `[Q23]`（使用者原話，原文分五行）：「對，照這個讀法繼續」「已經用基岩蓋好的舊艙要轉換成合金而且造型也有指示要改」「投影艙（穿越後在對面宇宙出現的那座）的外殼，也改成合金造型你可以科幻一點」「生存模式下什麼時候挖得動。只有沒通電、沒在使用中的原艙才挖得動，挖了會掉回方塊；投影艙一律挖不動。」「回原艙的等待 5 分鐘上限忘記是甚麼意思了」。最後一行由 controller 以白話重述後另問（第 24 題）。
  - `[Q24]`（AskUserQuestion；題目與選項由 controller 撰寫）：題目「回原艙的等待要怎麼處理？情境：你在別的宇宙（投影艙 B）選了走廊的回家門之後，會先回到 B 艙裡，門口變成量子膜，系統在背景確認原艙 A 能不能回（A 那一帶要能載入、A 要通電而且完好、存檔都已確認）。平常很快就好；但如果 A 一直確認不了，玩家就一直站在 B 艙裡等，比較器停在 11，畫面上沒有任何說明。其實關門就能取消，只是沒人告訴你。另外兩種出發（從原艙出發、從投影艙去新宇宙），你已經選了「5 分鐘上限，逾時取消」再加等待提示。」使用者選「只加提示，不設上限（建議）」，選項說明：「等待時在畫面下方提示在等什麼，並告訴你「關門可以取消」；不會自動取消，A 一恢復就照常回家。初步判斷不用為這一項改 M7 的保護檔（spec 會核實）。代價：A 若長時間確認不了，要玩家自己關門取消。」未選：「提示＋5 分鐘上限，比照出發」「維持現狀」。
  - `[Q25]`～`[Q27]`（2026-12-10 15:0x，AskUserQuestion 三題；題目與選項由 controller 撰寫；原文存 M9 SDD `user-m9-ruling-q25-27-20261210.json`）：
    - `[Q25]` 題目「生存配方要多貴？外殼改成合金之後，一座量子艙要 192 塊合金外殼、25 塊艙門、1 個控制器（艙門與控制器的配方也用合金）。三組都是原版材料、工作台 3×3 合成。參考：出發要喝的量子態藥水本來就要回響碎片（古城）與地獄疹瘩。」（「地獄疹瘩」是 controller 打錯字，原意是「地獄疙瘩」；照錄原文。）使用者選「中等：鐵、黑曜石、紫水晶（建議）」，選項說明：「合金＝4 鐵錠＋4 黑曜石＋1 紫水晶碎片，一次 8 塊；艙門＝4 合金＋4 紫水晶碎片＋1 終界珍珠，一次 5 塊；控制器要終界之眼、2 片回響碎片、比較器與紅石方塊。一座艙約 108 鐵錠、108 黑曜石、47 紫水晶碎片、6 終界珍珠、2 回響碎片。要去過地獄和古城，和藥水同一個進度；量大但都可再生。」未選：「便宜：銅與紫水晶」「昂貴：哭泣黑曜石、獄髓、地獄之星」。
    - `[Q26]` 題目「要不要用遊戲進度限制什麼時候能做量子艙的方塊？原版的配方任何人隨時都能合成，「進度」通常只決定配方書什麼時候顯示那個配方。」使用者選「不擋合成，拿到材料時顯示（建議）」，選項說明：「原版做法：配方隨時都能用，配方書在你第一次拿到關鍵材料（例如紫水晶碎片、合金）時才出現對應的配方。工作量最小。」未選：「另加「量子艙」成就分頁」「真的擋住合成」。
    - `[Q27]` 題目「別人拆你的艙怎麼辦？你在上一題定了「只有沒通電、沒在使用中的原艙才挖得動，挖了掉回方塊」；M9 又不做權限（第 12 題）。所以多人伺服器上，任何人都能拆走別人沒通電、閒置的艙並拿走方塊（也可以先拆掉紅石電源再挖），那座艙在其他宇宙的投影會變成 Dead Chamber（不能再用）。單人世界不受影響。」（「上一題」指第 23 題。）使用者選「接受，寫進已知限制（建議）」，選項說明：「維持第 12 題「M9 不做權限」，README 的已知限制寫清楚這件事；多人伺服器要防，只能靠伺服器自己的保護外掛或規則。權限留給以後。」未選：「只有 OP 與單人主機能拆」。
  - `[Q28]`、`[Q29]`（2026-12-10 15:3x，AskUserQuestion 兩題；題目與選項由 controller 撰寫；原文存 M9 SDD `user-m9-ruling-q28-29-20261210.json`）：
    - `[Q28]` 題目「概念圖（docs/mc量子盒構造1、2.png）上，控制器左右兩格外殼各有一條紫色燈條，門框旁也有燈條與角落燈點。外殼改成合金之後，這些「依位置不同的外殼裝飾」要做嗎？（艙內的光柱、機台在第 5 題已定不做，不在這題範圍。）」使用者選「只做控制器兩側燈條（建議）」，選項說明：「控制器左右各 1 格合金畫紫色燈條，其餘外殼是同一種合金。做法和門板拼十字一樣：伺服器把「這格是燈條」寫進方塊，舊艙轉換、投影修補時一起寫。每座艙只多 2 格，工作量小～中。」未選：「燈條、門框燈條與角落燈點都做」「都不做，外殼全部同一種樣子」。
    - `[Q29]` 題目「投影艙（穿越後在對面宇宙出現的那座）的外殼你說「也改成合金造型你可以科幻一點」。投影艙要和原艙同一種樣子，還是另一種更科幻、一眼就看得出是投影的樣子？」使用者選「和原艙同一種，合金本身畫得科幻（建議）」，選項說明：「原艙與投影艙都用同一種合金，合金材質照概念圖的深色金屬加科幻細節來畫。最簡單；截圖確認時你要另一種樣子，可以再改。」未選：「投影艙另一種樣子」。
- `[Sum]`：M9 note「範圍摘要」節（controller 依原文整理，衝突時以題目原文為準）。
- `[Ctl-1]`、`[Ctl-2]`：M9 note「範圍摘要」節末「controller 的決定（不是使用者裁示）」的兩點（已解除封存列的開服提醒；解除提示字句）。
- `[Ctl-fix1-n]`：controller 交給 fix1 起草者的第 n 項決定，不是使用者裁示。n＝1～19 依序對應第 16 節 A.5～A.23；n＝11～19 是 controller 依研究稿二 15.1、15.2 採用的外殼合金與生存取得的決定。n＝20～25 是 controller 對 fix1 報告第 8 節的處置：n＝20 是 A.24、n＝21 是 A.25、n＝22 是 A.28、n＝23～25 是 A.29（A.26、A.27 是 [Q28]、[Q29] 的落實）。
- `[Ctl-fix2-n]`：controller 交給 fix2 的第 n 項決定（n＝1～6），不是使用者裁示；依序對應第 16 節 A.30～A.35。原文在 M9 note「最新」節的「spec fix1、fix2 與審查」小節，以 note 為準。
- `[R①]`～`[R⑦]`：M9 note「沿用 M8 的常駐規則」節第①～⑦項。
- `M8§x`、`M8 Dn`、`M8 Vn`、`M8 R-n`：M8 spec `2026-12-06-m8-continuous-travel-design.md`。`M7§x`、`M7 v1.6 A`～`E`：M7 spec `2026-11-13-m7-return-home-design.md`。`M5§x`：M5 spec `2026-10-01-m5-collapse-passage-design.md`。`S5:n`、`S7:n`、`S8:n` 指上述三份 spec 第 n 行。`D:n` 指設計文件 `docs/quantum_superposition_chamber_design.md` 第 n 行。
- `[D-n]`：起草者的技術設計提案，經審查才採用；第 8 節逐條寫理由與替代方案。標「controller 的決定」的是 M9 note 或 controller 交辦已寫明的決定，本文只落實。
- 「讀碼」：依本工作樹程式碼讀得；「推論」：讀碼推得、未以測試或執行證實；「javap」：研究稿二以 `javap -c -p` 反組譯 Loom 快取的 Yarn 1.21+build.9 `minecraft-common` 核過（本文沒有重做）；「javap（fix2）」：fix2 起草者以 `javap -c -p` 反組譯 Loom 快取的 Yarn 1.21+build.9 `minecraft-clientOnly`（`ClientPlayerInteractionManager`）核過；「Fabric 原始碼（fix2）」：fix2 起草者讀 Gradle 快取的 `fabric-events-interaction-v0-0.7.12+ba9dae06d1-sources.jar`（Fabric API 0.102.0+1.21 的事件模組）核過；「原版推論」：依 Minecraft 1.21 原版行為的記憶，沒有反組譯核對；「未核」：沒有核對。
- 引用來源原文時加引號，而且逐字；轉述不加引號。提示字句草案、名詞與自訂名稱也用引號標示，那些不是引用。

## 1. 範圍、名詞、交付與玩家可見狀態機

### 1.1 名詞

| 名詞 | 定義 |
| --- | --- |
| 舊列 | 從原艙 A 出發的 session 列（M4～M6 的 schema5 形狀，沒有 `RecordVersion`），塌縮與準備由 `CollapseService` 推進（M5§5）。 |
| 一般門列 | M8 的 RecordVersion 3 列，已選一般門、`Destination=UNIVERSE`（M8§5.3），準備由 `HomePassage` 推進。 |
| HOME 列 | M7 的 RecordVersion 2 列（含選了 HOME 的 M8 列，M8 D-2）：回原艙 A 的旅程，準備由 `HomePassage` 推進。 |
| PREPARE 段 | 一段連續的 PREPARE：出發艙的閘門成立、流程進入 PREPARE 的那一個 server tick 起，到離開 PREPARE（閘門失效退回 WAITING、提交 PASSAGE_READY、進 SEALED、終局）為止。舊列的起點是 `CollapseService.enterPrepare`（`collapse/CollapseService.java:524`），一般門列與 HOME 列是 `HomePassage.enterPrepare`（`collapse/HomePassage.java:636`）。 |
| 準備逾時 | 舊列與一般門列：同一個 PREPARE 段持續到 `PREPARE_TIMEOUT_TICKS`＝6000 server ticks 仍未提交 PASSAGE_READY（第 2 節）。HOME 列沒有準備逾時（[Q24]）。 |
| 出發被拒 | 供電協調的資格預覽已通過（出發條件都齊），呼叫 `start` 卻回 `REJECTED`，比較器停在 7（第 3 節，[Q10]）。 |
| 舊外殼 | 已拆除的原艙（舊 UUID）在某個平行宇宙留下的投影艙，也就是 Dead Chamber（M8§1.1），以及它從沒完成的投影位置（ledger 只有 PENDING 的那種，4.2）。 |
| 接管 | 新艙（新 UUID）到某個宇宙準備投影時，把同一位置的舊外殼改登記成自己的投影艙（第 4 節，[Q11]）。接管一律不清空艙內、不致死（[Q11]、[Q19]、[Ctl-fix1-2]）。 |
| 同一位置（site） | 同一個宇宙、同一個 role（OVERWORLD）、同一個投影 Controller 位置（`ControllerPos`）、同一個朝向（`OutwardFacing`）；與 `ProjectionLedger.Entry.sameSite` 去掉 chamber 之後的欄位相同（`collapse/ProjectionLedger.java:54-57`）。 |
| site 對齊 | 以已確認的 projection ledger 中同一位置的紀錄（不含 SUPERSEDED），取代保護索引中同一位置的紀錄（4.3 第 0 步，[D-25]）。 |
| 門板位置（panel） | bulkhead 的新方塊狀態屬性，0＝未拼好，1～25＝在 5×5 門板中的位置（5.2）。 |
| 燈號（lamp） | Controller 的新方塊狀態屬性，0～5 對應 6 種燈號（5.3，[Q14]）。 |
| 合金 | 新方塊 `quantumchamber:adaptive_alloy`（zh_tw「自適應合金」、en_us「Adaptive Alloy」，材質截圖確認時可改名），[Q22] 的「主動適應的合金」：原艙、投影艙與走廊（走廊頁、入口艙）的外殼（6.1、文末修訂 R-7；投影與原艙同一種，[Q29]）；方塊狀態 `deco`、`facing` 表示依位置的裝飾（文末修訂 R-2）。 |
| 外殼格 | 7×7×7 的邊界扣掉門板 25 格與 Controller 1 格，共 192 格（6.1.1）。結構判定在外殼格永久逐格接受基岩與合金（6.1.3）。 |
| 裝飾格（deco） | 外殼格中依位置畫裝飾圖的格（58 格，文末修訂 R-3），含 Controller 左右兩格的燈條（`deco=1`，[Q28]）。合金的方塊狀態 `deco`（種類）與 `facing`（朝向）。 |
| 外殼轉換 | 供電協調器或投影寫入器把外殼格中的基岩換成合金，並讓每一格的 `deco`、`facing` 等於位置的目標（6.1.5、6.1.6、文末修訂 R-3）。 |
| 外觀維護寫入 | 供電協調器（與投影寫入器）對艙寫的 `lamp`、`panel` 與外殼轉換（含裝飾）；不屬於旅程對 A 的寫入（第 15 節）。 |
| 可挖 | 生存模式的玩家用鐵鎬以上的鎬子挖得動、掉回方塊；條件見 6.1.7。 |

### 1.2 玩家看得到的行為

| 條款 | 本次交付 | 來源 |
| --- | --- | --- |
| 準備逾時 | 從原艙出發，或從投影艙經一般門出發，目的地準備超過 5 分鐘：這趟自動取消，參與者看到「目的地準備逾時，這趟已取消」，出發艙的門恢復一般開門；要再出發得有人親手重新關門。 | [Q9]、第 2 節 |
| 等待提示 | 準備超過 10 秒還沒好時，艙內的參與者每 10 秒看到一次「在等什麼」與「關門可以取消這趟」。回原艙 A 的旅程（HOME 列）也有等待提示，但不會自動取消。 | [Q9]、[Q24]、[D-6]、[D-28] |
| 出發被拒 | 條件都齊卻被系統拒絕（例如有參與者還在另一趟旅程、走廊容量已滿）時，艙內參與者看到原因，同一原因約每 10 秒一次；經 Controller 關門的人當下就看到原因；比較器仍是 7，出發邏輯不變。 | [Q10]、第 3 節 |
| 原地重建 | 在原艙的同一位置、同一朝向重蓋的艙（新 UUID），抽到舊艙去過的宇宙時，接管那裡的舊外殼：不封存；艙內的東西保留；不致死（只有站在要修的外殼、Controller、門格上的人會讓接管等待）；之後那座投影艙可以再出發、可以回家。沒有蓋在原位置、原朝向的重建，照舊永久封存。 | [Q11]、[Q17]～[Q19]、第 4 節 |
| 外觀 | 艙門拼好時是一整面紫色十字大圖，控制器是發光的青色並有 6 種燈號；外殼是合金，依位置帶裝飾：正面有控制器兩側燈條、門框直燈條與燈點，艙內有地板十字光與中心、內壁光柱、通風口、格柵、天花板核心，光條類發光；旅程中與通道開時艙心有紫色能量柱粒子；走廊牆也是合金（入口艙帶裝飾）；原艙與投影艙同一種合金；走廊門與回家門維持單格面板、不發光；7×7×7 的大小與形狀不變，舊艙自動換新外觀。 | [Q4]～[Q7]、[Q13]、[Q14]、[Q22]、[Q23]、[Q28]、[Q29]、[Q37]～[Q40]、第 5 節、6.1、文末修訂 R-1；燈條發光是起草者的提案 [D-41] |
| 生存取得 | 合金、艙門、控制器都能在工作台合成（[Q25] 的中等配方）；配方隨時能用，配方書在拿到紫水晶碎片或合金時出現（[Q26]）。 | [Q21]、[Q25]、[Q26]、6.1.4 |
| 外殼合金與轉換 | 原艙與投影艙的外殼是合金；已用基岩蓋好的舊艙在閒置時（永久封存的艙在解除之後）自動轉成合金，舊投影在被造訪或載入時轉成合金；依位置的裝飾隨轉換一起出現。 | [Q22]、[Q23]、[Q28]、6.1.5、6.1.6 |
| 生存挖掘 | 只有沒通電、沒在使用中的原艙挖得動（合金、艙門、控制器，用鐵鎬以上），挖了掉回方塊；挖控制器就是拆除。未登記的艙、零散放的這三種方塊、已拆除原艙留下的合金與艙門也挖得動。投影艙與走廊一律挖不動，挖時看到「挖不動」的提示。這三種方塊不能放在平行宇宙與走廊，創造模式也一樣。 | [Q23]；後兩句與「未登記也挖得動」是 controller 的決定（[Ctl-fix1-15]、[Ctl-fix2-3]、[Ctl-fix2-4]）；「挖時看到挖不動的提示」是起草者選的新 key，controller 已採用（[D-44]）；6.1.7 |
| 權限 | 不做（任何人仍可停用別人的原艙；全員創造的伺服器上任何人都能拆別人已斷電的原艙；多人伺服器上任何人都能挖走別人沒通電、閒置的艙）；README 補寫成已知限制。 | [Q8]、[Q12]、[Q27]、6.2 |

### 1.3 交付

- 程式、資源（模型、blockstate、材質、lang、配方、掉落表、配方書進度、tags）與測試（第 11、12 節）。
- README 更新：補寫權限的三點已知限制（[Q12]、[Q27]），並更新逾時、等待與被拒提示、原地重建、外觀、外殼合金、生存取得與挖掘、降版的說明（第 12 節）。
- 材質截圖確認（[Q6]，5.6；含合金）。
- 試玩版（[Q3]，11.4）。
- 這三件是 M9 note ⑥寫明的「使用者裁示範圍內的交付」（controller 讀法）。

### 1.4 不做

依 M9 note「不在 M9 範圍」節，並補充本文各自標了來源的項目（HOME 列不設上限、走廊外殼、配方的硬門檻等）：
- 停用與拆除權限（[Q8]、[Q12]、[Q27]，6.2）；離線參與者（[Q2]）。
- 另外三種沒有上限的等待（[Q10] 未選）：兩次 `/reload` 重疊後新宇宙一直等到重開服（RESOLVE 等待）、回程檢查票的無限退避（T4 檔 `HomeRootTickets`）、收尾時當站投影艙不完整讓整座艙一直忙碌。
- HOME 列的準備（回原艙 A）不設上限、不自動取消（[Q24] 所選「只加提示，不設上限（建議）」）；它的等待提示見 2.5。
- 外觀：走廊門拼大圖（[Q13] 未選）、裝飾方塊與改結構（[Q5] 未選）、真正的自發光（[Q7] 未選）、「永久封存」獨立燈號（[Q14] 未選）。依位置變化的外殼裝飾照文末修訂 R-3（[Q38]，取代 [Q28] 的「只做控制器兩側燈條」）；走廊頁的裝飾不做（[Q40] 未選）；佔格的裝飾方塊、中央實體柱與天花板凹槽不做（[Q5] 未選、[Q39]「只用粒子」）；裝飾的光照不隨狀態變化（文末修訂 R-1）；正式的 9×9×9 不做（[Q37]）。投影艙另一種樣子不做（[Q29] 未選）。
- （v1.4 刪除：走廊改成合金，[Q40]，文末修訂 R-7。）
- 配方的硬門檻與「量子艙」成就分頁（[Q26] 未選）。
- 重建的艙繼承舊身分，或新艙不抽舊艙去過的宇宙（[Q11] 未選）。
- M8 note「不在 M8 範圍」與「M8 已知限制與技術債」表的其他項目，除非 M9 的審查判為 Critical／Important。
- `FamilyCapabilityVersion` 維持 0；平行宇宙只有主世界（M6 v1.7）。

### 1.5 玩家可見狀態機（[Q21]）

[Q21] 使用者原話：「好，把第 1 項（生存配方）也放進 M9，感覺沒有嚴謹定義細節遊玩會有很多隱式狀態機」；controller 回覆的讀法經使用者以「對，就照這個讀法，完成後給我提示詞」確認，讀法原文見 M9 note 第 21 題。本節依該讀法列出：原艙、投影艙、Dead Chamber 和一趟旅程各有哪些狀態；狀態之間在什麼條件下轉移；每個狀態下玩家看到的燈號、比較器值和提示字句。M9 新增的逾時、被拒、接管、燈號、外殼轉換、可挖與生存取得都在其中。

規則：
- 本節是 M9 的玩家可見行為的總表。5.3 的燈號表、第 10 節的提示表、第 2～4 節與 6.1 的提示時機都要和本節一致；不一致時以本節為準並改其他節（[Ctl-fix1-7]）。
- 「內部對應」欄標出讀碼出處。玩家看不到的內部狀態（例如 roll-forward、隔離、退避計時、`reconciledOffOrigins`）不另列狀態，只寫它落在哪個玩家可見狀態。
- 燈號由比較器的狀態與 Dead 判定唯一決定（5.3、[D-17]）：燈號與比較器永遠一一對應，只多分出 Dead Chamber（[Q14]）。下表的「燈號」都是 M9 之後的行為；比較器值都是 M8 現行、M9 不改。
- 「可挖」只指生存模式（6.1.7）；創造模式照舊只受保護限制，不掉落。

#### 1.5.1 燈號、比較器與 Controller 字句的對照

| 燈號（lamp） | 內部 `ChamberState`（`chamber/ChamberState.java`） | 比較器（`chamber/ChamberStatusSignal.java:20-28`） | 點 Controller 切換門之後的艙體字句（現行，literal，`chamber/ChamberControllerBlock.java:96-109`） |
| --- | --- | --- | --- |
| 0 熄滅 | INVALID，而且不是 Dead | 0 | 沒電：「艙門已切換；目前未供電。」；有電：「艙門已切換；量子功能已停用或結構無效。」 |
| 1 待機 | IDLE | 3 | 「已供電保護；請關門、進艙並讓全員取得 QuantumState。」 |
| 2 就緒 | READY | 7 | 「條件已齊，等待啟動。」；M9：同一 tick 出發被拒時改送被拒提示（3.3、[D-27]） |
| 3 旅程中 | ARMED | 11 | 「艙體已進入量子準備、活動或安全返還狀態。」 |
| 4 通道開 | PASSAGE | 15 | 原艙 `m5.controller_passage`；投影艙的回程 `m7.controller_passage`；一般門 `m8.controller_passage`（`M7HomeFeedback.controllerPassageKey`） |
| 5 Dead Chamber | INVALID，而且是投影、`deadChamber` 為真 | 0 | 同燈號 0 的字句；全員資格成立的關門另送 `m8.dead_chamber`，送了就不送艙體字句（`ChamberControllerBlock.java:95`） |

- 艙體字句的「沒電」先判斷（`!controller.wasPowered()`，`:97`），再看狀態。結構不完整時點 Controller 不切換門、沒有字句（`:78`）。
- 同一位玩家同一 tick 已收到在地提示（`m7.chamber_busy`、`m8.dead_chamber`、`m7.entry_unverified`，或 M9 的被拒提示）時，不送艙體字句（M8 T15 H05；M9 擴充見 3.3）。

#### 1.5.2 原艙 A

| ID | 玩家可見狀態 | 內部對應（讀碼） | 燈號 | 比較器 | 門 | 提示 | 生存可挖（6.1.7） |
| --- | --- | --- | --- | --- | --- | --- | --- |
| A0 | 未登記、還不是艙（缺 Controller、缺門格或外殼不完整） | registry 沒有這個位置的紀錄；`ChamberDetector.validate` 不通過（`chamber/ChamberDetector.java:7-33`）；Controller 若在，協調回 INVALID（`ChamberPowerCoordinator.java:90-93`） | 0（有 Controller 時） | 0 | 一般方塊 | 點 Controller：不切換門、沒有字句（`ChamberControllerBlock.java:78`） | 可（不在任何已登記原艙的範圍內；重疊到另一座已登記原艙範圍的格依那座艙判斷） |
| A0r | 已登記、結構不完整（生存挖掉一格外殼或門板之後最常見） | registry 有紀錄、沒有 destroyed；`reconcile` 照走（`ChamberPowerCoordinator.java:107-125`），資格預覽因結構無效不通過（`ChamberActivationEvaluator.java:9-11`）：有電時 power state POWERED、`ChamberState` INVALID（`ChamberPowerCoordinator.java:257`、`:265`；latch 或重試記號仍在時先回 IDLE，燈號 1、比較器 3，`:261-263`），沒電時照 A2／A3 的斷電路徑核對到 OFF；presence NONE（讀碼，v1.1 規格席 S-I1） | 0（latch 時 1） | 0（latch 時 3） | 點 Controller 不切換門、沒有字句（`:78`） | 有電時挖被拒並看到 `m9.mine_refused`；補格被既有保護擋下（M9 不加提示） | 有電、或還沒核對到 OFF：不可，也補不回缺的格（整個 7×7×7 受保護，`ChamberProtectionService.java:105-118`）；OFF 而且已核對：可，也補得上 |
| A1 | 結構完整、未登記（沒電，或登記被拒） | `existing==null`，而且 `!powered`、bounds 沒載入，或 `registerOrigin` 被拒（例如與另一座原艙相交，`ChamberRegistry.java:37-43`）（`ChamberPowerCoordinator.java:90-98`） | 0 | 0 | 可開關 | 沒電：「艙門已切換；目前未供電。」；有電而登記被拒：「艙門已切換；量子功能已停用或結構無效。」 | 可（同 A0 的重疊規則） |
| A2 | 已登記、沒電、閒置（含斷電返還完成） | registry power state OFF，本 instance 已核對（`ChamberProtectionService.java:84-118`），presence NONE | 0 | 0 | 可開關 | 同 A1 | 可（開服或區塊載入後要等第一次協調，約 1 秒；Controller 此刻有紅石輸入時不可） |
| A2r | 已登記、沒電、返還還沒完成 | power state RETURNING 或 UNKNOWN（`:236-255`） | 0 | 0 | 可開關 | 同 A1 | 不可 |
| A3 | 停用 | `record.enabled()==false`（`:258`） | 0 | 0 | 可開關 | 有電時「…量子功能已停用或結構無效。」；維護手勢的 `maintenance.*` | 沒電、閒置時同 A2；有電時不可 |
| A4 | 待機 | IDLE：有電、啟用，資格預覽回 IDLE（門開、艙內沒人或有人沒藥效，`ChamberActivationEvaluator.java:12-15`），或 latch、重試記號、`activationBlocked`（`:261-266`） | 1 | 3 | 可開關 | 「已供電保護；…」 | 不可（有電） |
| A5 | 就緒（出發中，或出發被拒） | READY：presence ARMING（`:260`），或 `start` 回 STAGING／REJECTED（`:268-272`） | 2 | 7 | 關著 | 「條件已齊，等待啟動。」；被拒時 M9 被拒提示（第 3 節） | 不可 |
| A6 | 旅程中（本艙出發的旅程在走廊、返還、塌縮、準備、封存，或同艙另一端有旅程） | ARMED：presence ACTIVE、RETURNING、COLLAPSE、BUSY，或協調失敗的保護（`:222-235`、`:245`、`:259`、`:273-276`） | 3 | 11 | 依旅程（1.5.4） | 依旅程；關門時同艙另一端忙送 `m7.chamber_busy` | 不可 |
| A7 | 通道開 | PASSAGE：presence PASSAGE、有電、啟用（`:234`） | 4 | 15 | passable 量子膜 | `m5.passage_opened`；點 Controller `m5.controller_passage` | 不可 |
| A8 | 永久封存（仍佔住） | presence COLLAPSE（SEALED 永久原因），ARMED | 3 | 11 | 關門或一般開門（M5§11） | 進入時 `m5.sealed` | 不可 |
| A9 | 永久封存已解除（停用＋斷電；結構可以不完整） | M7 v1.6 D：`releasePermanentSeal`，power state OFF、INVALID（`:372-381`；BUSY 分支 `:224`、COLLAPSE 分支 `:229-230`）；封存列仍在，presence 仍是 COLLAPSE（舊列）或 BUSY（HOME 列、一般門列）（`superposition/SuperpositionSessionManager.java:307-319`；v1.1 技術席 T-M2） | 0 | 0 | 結構完整時可開關；結構不完整時點 Controller 不切換門 | 結構完整時同 A1（沒電：「艙門已切換；目前未供電。」，`ChamberControllerBlock.java:97`）；結構不完整時同 A0r：點 Controller 不切換門、沒有字句（`:78`）（v1.2 規格席 S2-M2） | 可（研究稿二 7.2：OFF 而且已核對；[Q18] 封存的舊紀錄不算進行中）；挖掉的格在 OFF 期間補得上 |
| A10 | 已拆除 | registry 移除紀錄（`chamber/ChamberRegistry.java:119-129`），Controller 不在 | — | — | — | 創造：`maintenance.dismantled`；生存：Controller 掉落 | 剩下的合金與門板都可（不在任何已登記原艙的範圍內）；基岩挖不動 |

外殼的樣子（與上表正交）：

| 外殼 | 條件 | 轉換 |
| --- | --- | --- |
| 全合金、裝飾齊 | 已登記而且已轉換（192 格等於文末修訂 R-3 的表） | — |
| 全合金、裝飾不齊 | 玩家用合金新蓋、還沒登記（放下的合金都是 `deco=0`）；或裝飾格被挖掉補回 | 同下一列的條件成立時補寫裝飾 |
| 基岩或混合 | M8 以前蓋的、創造模式用基岩蓋的、轉換中當機留下的混合 | 已登記、結構完整、bounds 已載入，而且（presence NONE、power state OFF 或 POWERED）或（M7 v1.6 D 解除的即時條件成立：實際電位 LOW、已停用、只剩已確認的永久封存；presence 是 COLLAPSE 或 BUSY）時，協調器在 `reconcile` 之前把外殼寫成文末修訂 R-3 的表（6.1.5）；A6～A8 期間不轉；A9（M7 v1.6 D 解除之後，舊列、HOME 列、一般門列的封存都一樣）結構完整時會轉；A0r 不轉 |

原艙的轉移（條件都讀碼或依 6.1）：

| 從 | 到 | 條件 | 玩家看到 |
| --- | --- | --- | --- |
| （無） | A0 | 取得材料：合金、艙門、控制器在工作台合成（[Q25]，6.1.4）；配方書在第一次拿到紫水晶碎片時出現合金、拿到合金時出現艙門與控制器（[Q26]）。放置：只能放在主世界、地獄、終界（6.1.7）；控制器的朝向是放置者面向的反方向（`ChamberControllerBlock.java:41-44`），要站在艙外、面向門牆放才會朝外。 | 配方書的提示（原版）；在平行宇宙或走廊放不下並看到 `m9.place_refused` |
| A0 | A1 | 未登記的艙結構完整：7×7×7、外殼 192 格是基岩或合金（可混，6.1.3）、25 格門、Controller 在 local (3,6,0)。（已登記的艙結構不完整是 A0r，不是 A0。） | — |
| A1 | A4 或 A5 | 第一次在有電、結構完整、bounds 已載入時協調：`registerOrigin`（`ChamberPowerCoordinator.java:90-103`）；同一次刷新轉換外殼並寫燈條格（6.1.5）、補寫門板位置與燈號（5.2、5.3）；之後依資格預覽。 | 燈號亮起、門拼成十字、基岩外殼變成合金、控制器兩側的燈條亮起 |
| A4 | A5 | 有電、啟用、門關、艙內全員有 QuantumState、沒有 latch／重試記號／`activationBlocked`（`:261-266`）。 | — |
| A5 | A6 | `start` 成功入場（ARMING 之後 SUPERPOSITION）。 | — |
| A5 | A5（被拒） | `start` 回 REJECTED：比較器停在 7，艙內參與者看到被拒原因（第 3 節）。 | 被拒原因 |
| A6 | A7 | 本艙的旅程提交 PASSAGE_READY、有電、啟用。 | `m5.passage_opened` |
| A6、A7 | A4（latch） | 旅程結束：參與者關門的終局、通道結束、M9 的準備逾時（2.3）；有 latch 時比較器 3，要有玩家親手由開切成關才再出發（M7 v1.6 A）。 | 逾時時 `m9.prepare_timed_out` |
| A6 | A8 | 本艙的旅程進入永久原因的 SEALED。 | `m5.sealed` |
| A8 | A9 | 停用、斷電，而且只剩已確認的永久封存（M7 v1.6 D；舊列、HOME 列、一般門列的封存都一樣）。解除的那一次協調就在 `reconcile` 之前把基岩外殼轉成合金（6.1.5 的 (4b) 用與解除相同的即時條件，[Ctl-fix1-20]、[Ctl-fix2-2]、v1.2 技術席 T2-M1）。 | 外殼變成合金、燈條出現（燈號 0） |
| A9 | A8 | 重新啟用或重新供電：解除只在「停用、沒電、只剩永久封存」時成立（`ChamberPowerCoordinator.java:373-375`）；presence 仍是 COLLAPSE 或 BUSY，`reconcile` 回 ARMED（`:223-235`），power state 改成 POWERED 或 RETURNING。保護恢復；外殼轉換與生存挖掘停止（v1.1 規格席 S-M3）。 | 燈號 3、比較器 11 |
| 任何有電的狀態 | A2r → A2 | 斷電（旅程中斷電的處置照 M5§7.3、M7，不改），返還完成、協調核對之後 OFF。 | — |
| A2、A3（沒電、閒置） | A0r | 生存模式挖掉一格外殼或門板：結構不完整；registry 紀錄保留（不是拆除）（研究稿二 7.3）。這座艙的投影的回家門檢查得到 `INVALID_STRUCTURE` 而鎖住（M7）。 | 方塊掉落 |
| A9 | A9（結構不完整） | 同上；封存列仍在，所以重新供電或啟用時回到 A8（不是 A0r）。 | 方塊掉落 |
| A0r | A0r | 供電：保護恢復，燈號 0、比較器 0；挖與補都被擋下（研究稿二 7.3）。 | 挖時 `m9.mine_refused`；補格沒有 M9 提示 |
| A0r | A2 或 A3 | 沒電、核對到 OFF 之後把缺的格補回（合金、艙門或基岩；6.1.3）：結構完整；之後供電照 A2／A3 → A4、A5。 | — |
| A2、A3、A9、A0r（OFF、已核對） | A10 | 創造模式攻擊 Controller（`ChamberMaintenanceInteraction.java:40-74`）；或生存模式挖 Controller（6.1.7：走 `dismantleOrigin`，Controller 掉回方塊、不帶 block entity 的資料）。拆除之後這座艙在所有宇宙的投影都是 Dead Chamber（M8 第 6 節）。裝飾格的合金挖下來是一般合金（6.1.2、文末修訂 R-9）。 | 生存：Controller 掉落；創造：`maintenance.dismantled` |
| A10 | A0～ | 在原地同位置、同朝向重建：新 UUID；之後到舊艙去過的宇宙會接管舊外殼（第 4 節，1.5.3 的 B8）。 | — |

#### 1.5.3 投影艙 B（含 Dead Chamber 與被接管的舊外殼）

投影艙的狀態由 `ChamberPowerCoordinator.reconcileEntry`（`:325-355`）決定；「已核實」是 `entryVerified`（投影已核實、原艙仍登記，`HomeEndpointAuthority.resolveEntry`，`collapse/HomeEndpointAuthority.java:25-27`）。投影艙在任何狀態都挖不動（[Q23]；6.1.7 的維度閘門：平行宇宙裡這三種方塊在生存模式連裂痕都不出現），生存模式的玩家每次開始挖都看到 `m9.mine_refused_projection`「投影艙與走廊的方塊挖不動。」（[D-44]、[Ctl-fix2-3]）。外殼：新寫入與修復寫帶裝飾的合金（文末修訂 R-3；與原艙同一種合金，[Q29]）；舊的基岩投影在載入時（已核實或 Dead）或下一次被造訪修復時轉成合金（6.1.6）。

| ID | 玩家可見狀態 | 內部對應（讀碼） | 燈號 | 比較器 | 提示 |
| --- | --- | --- | --- | --- | --- |
| B0 | 未核實 | `existingEntry` 為空（索引退化、ledger 未確認、`uniqueSite` 不唯一、catalog 或世界不符、結構不完整，`HomeEndpointAuthority.java:43-95`），presence NONE 或 BUSY → INVALID（`ChamberPowerCoordinator.java:329`、`:345`） | 0 | 0 | 全員資格成立的關門：`m7.entry_unverified` |
| B1 | Dead Chamber | 投影已核實但原艙 DEAD（`HomeEndpointAuthority.deadChamber`，`:33-35`），沒有佔住它的列 → INVALID | 5 | 0 | 全員資格成立的關門：`m8.dead_chamber` |
| B2 | 已核實、沒電 | `startEntry` 的 `!powered`（`:345`） | 0 | 0 | 「艙門已切換；目前未供電。」 |
| B3 | 待機 | IDLE：資格預覽回 IDLE，或 latch、重試記號（`CandidateRetryRequiresLow`）、`activationBlocked`（`:346-350`） | 1 | 3 | 「已供電保護；…」 |
| B4 | 就緒（出發中，或出發被拒） | READY：presence ARMING 有電，或 `start` 回 STAGING／REJECTED（`:330`、`:351-353`） | 2 | 7 | 被拒時 M9 被拒提示（第 3 節） |
| B5 | 旅程中 | ARMED：presence ACTIVE（有電）、RETURNING、COLLAPSE（本站的列在塌縮、準備或封存）、BUSY 而且已核實（`:329-333`） | 3 | 11 | 關門時同艙另一端忙送 `m7.chamber_busy`；PREPARE 的等待提示（2.5） |
| B6 | 通道開 | PASSAGE 有電（`:333`）；沒電時是 B5 | 4 | 15 | `m5.passage_opened`；點 Controller `m7.controller_passage`／`m8.controller_passage` |
| B7 | 永久封存（仍佔住） | 本站的列是永久原因的 SEALED，presence COLLAPSE → ARMED，不看是否已核實或原艙是否拆除（`:332`、`superposition/SuperpositionSessionManager.java:167-186`） | 3 | 11 | 進入時 `m5.sealed` |
| B8 | 被接管中 | 新艙 Y 的旅程在這裡完成接管寫入、修復與 checkpoint 之前（第 4 節）；site 對齊之後 `uniqueSite` 回 Y；結構完整時是 Y 的 B5（Y 有旅程，presence BUSY），否則 B0 | 3 或 0 | 11 或 0 | 留在艙內的人不受影響；站在要修的格上的人讓 Y 的修復等待（他自己不是參與者，不收提示） |

投影艙的轉移：

| 從 | 到 | 條件 |
| --- | --- | --- |
| （無） | B5 | 某座艙的旅程第一次在這裡寫入投影（M8 R-1 的第一次出現；外殼寫合金）；或接管（第 4 節）。 |
| B5 | B6 | 這一站的旅程（HOME 列或一般門列）提交 PASSAGE_READY、有電。 |
| B5、B6 | B3（latch）或 B4 | 這一站的旅程結束（收尾改門之前上 latch，M7 v1.6 A 事件 4；M9 的逾時同樣，2.3）。 |
| B5 | B7 | 這一站的列進入永久原因的 SEALED。 |
| B2～B6 | B1 | 原艙 A 被拆除（創造或生存，1.5.2 的 A10），而且沒有佔住這座艙的列。 |
| B1、B7、任何未被接管的舊外殼 | B8 | 新艙 Y（同一位置、同一朝向重建的艙）的旅程抽到這個宇宙，接管條件成立（4.2）。 |
| B8 | Y 的 B2～B6 | Y 的修復與 checkpoint 完成、READY；之後這座艙是 Y 的已核實投影，原本困在裡面的人可以從這裡出發、選 HOME 回到 Y 的原艙（[Q19] 所選說明「接管之後就能用這座投影艙回到新原艙」）。 |
| B8 | B0 或 B5 | Y 的這趟在接管寫入確認之後被取消（關門、逾時）：接管已成立（ledger 是 Y 的 COMPLETE）；外殼結構完整時是 Y 的已核實投影，否則未核實，下次 Y 再來時修復（4.4）。 |
| B0 | B2～B5 | 核實條件恢復（例如 ledger 收斂、索引重建於開服）。 |
| 任何（已核實或 B1，已載入、結構有效、COMPLETE） | 同一狀態 | 外殼轉換：寫成文末修訂 R-3 的表（6.1.6），燈號與比較器不變。 |

#### 1.5.4 一趟旅程（出發艙 E＝原艙 A 或投影艙 B）

| ID | 玩家可見狀態 | 內部對應（讀碼） | E 的燈號／比較器 | E 的門 | 提示 |
| --- | --- | --- | --- | --- | --- |
| T0 | 條件未齊 | 沒有列 | A4／B3 的 1／3，或 0 | 可開關 | Controller 字句（1.5.1） |
| T1 | 被拒（M9） | 沒有列；`start` 回 REJECTED | 2／7 | 關著 | 被拒原因，同一原因約每 10 秒（第 3 節） |
| T2 | 入場 | ARMING | 2／7 | 關著 | — |
| T3 | 走廊中 | SUPERPOSITION（presence ACTIVE） | 3／11 | — | 走廊的候選門、HOME 門（從投影艙出發時） |
| T4 | 已選門 | MEASURED；選 HOME 時先占住並檢查 A | 3／11 | — | 一般門「量子候選已鎖定，等待塌縮」、「候選已鎖定。」（M4 literal）；HOME `m7.checking_root`、鎖住時 `m7.root_*`、`m7.check_timeout`、`m7.select_failed`、`m8.home_selecting` |
| T5 | 返還與塌縮等待 | RETURNING，或 COLLAPSING 的 RETURN_PLAYERS／RELEASE_GEOMETRY／RESOLVE／WAITING（M5§7.3） | 3／11 | 一般狀態（玩家可開關，M5§7.3） | 提交 COLLAPSING 時 `m5.collapsed` |
| T6 | 準備中（門口是量子膜） | COLLAPSING 的 PREPARE（舊列 `OriginDoors.door` 的 `owns`；HomePassage `owns`，`collapse/HomePassage.java:1657-1664`） | 3／11 | sealed 量子膜 | M9：段開始滿 200 ticks 起每 200 ticks 一則等待提示（2.5；舊列、一般門列、HOME 列都有）；接管要等時是 TAKEOVER（4.2） |
| T6p | 準備暫停 | 提交 PASSAGE_READY 被拒之後的退避（舊列 `readyPaused`，一般門列與 HOME 列 PAUSED） | 3／11 | 一般開門 | 不送等待提示（門交還，關門不會取消） |
| T7 | 通道開 | PASSAGE_READY | 4／15 | passable 量子膜 | `m5.passage_opened`；到達 `m5.arrived_new`／`m5.arrived_existing`；回家 `title.quantumchamber.m7.home_arrived`；傳送失敗 `m5.passage_transfer_failed`／`m7.transfer_failed` |
| T8 | 封存 | SEALED | 3／11 | 關門或一般開門 | `m5.sealed`；可重試的原因依邊緣觸發重試，永久的照 M5§11（A8、B7） |
| T9 | 結束 | 列移除（舊列的 checked 終局；HOME 與一般門列的 CLOSE 收尾） | A4／B3（latch 時 1／3） | 依終局（參與者關門：關門；逾時與其他：一般開門） | 通道結束 `m5.passage_closed`；M9 逾時 `m9.prepare_timed_out` |

旅程的轉移（只列 M9 新增或改變的；其餘照 M5～M8）：

| 從 | 到 | 條件 | 玩家看到 |
| --- | --- | --- | --- |
| T0 | T1 | 資格預覽通過，`start` 被拒（第 3 節的五類） | 被拒原因（艙內參與者；經 Controller 關門的人當下就看到） |
| T1 | T2 | 原因消失，下一次協調出發成功 | — |
| T5 | T6 | PREPARE 的閘門成立（M5§7.3） | 門變 sealed 量子膜 |
| T6 | T6 | 等待（舊列、一般門列：LOADING、OCCUPIED、CONFIRMING、UNSTABLE、TAKEOVER；HOME 列：ROOT、CONFIRMING） | 段開始滿 200 ticks 起，每 200 ticks 一則等待提示 |
| T6 | T9 | 參與者關門（舊列與一般門列的終局、HOME 列的 `PARTICIPANT_CLOSED`） | 門關上、上 latch |
| T6 | T9 | **M9**：舊列或一般門列的 PREPARE 段滿 6000 ticks 仍未提交 READY（第 2 節）；HOME 列沒有這條轉移（[Q24]） | `m9.prepare_timed_out`；門一般開門、上 latch |
| T6 | T5 | 閘門失效（斷電、停用、結構失效） | 門改一般開門；計時結束（2.6） |
| T6 | T7 | 準備完成、提交 PASSAGE_READY（舊基岩投影在這一段的修復裡轉成合金，至多多一次 checkpoint，6.1.6；接管之後一定先 checkpoint，4.3、[D-42]） | `m5.passage_opened` |
| T6 | T6p | 提交 PASSAGE_READY 被拒，進入退避（舊列 `readyPaused`，一般門列與 HOME 列 PAUSED）：門交還一般開門 | 停止等待提示 |
| T6p | T6 | 退避結束、閘門仍成立：PREPARE 重新擁有門，門回到 sealed 量子膜；計時沒有中斷（2.2） | 等待提示依 2.5 恢復 |
| T6p | T9 | **M9**：舊列或一般門列的 PREPARE 段在退避期間滿 6000 ticks（退避期間照樣計時，2.2）；HOME 列沒有這條轉移 | `m9.prepare_timed_out`；門一般開門、上 latch |
| T6 | T8 | 目的端失敗而封存；位置部分重疊的舊外殼照舊 `PROJECTION_CONFLICT`（[Q17]） | `m5.sealed` |
| T7 | T9 | 全員跨過、到期、關門、斷電（照 M5§10.6、M7、M8） | `m5.passage_closed`（未跨越者） |

#### 1.5.5 外殼的玩家可見差異（摘要）

- 原艙與投影艙的外殼是同一種合金（[Q29]）；外殼依位置帶裝飾（文末修訂 R-3，[Q38]），光條類發光；未登記的艙在登記之前沒有裝飾。燈號 3、4 時艙心有能量柱粒子（文末修訂 R-8，[Q39]）。
- 永久封存仍佔住的原艙（A8）維持原本的外殼（基岩就是基岩），M7 v1.6 D 解除（A9）之後轉成合金（6.1.5，[Ctl-fix1-20]）。
- 沒再去過、沒載入的投影一直是基岩；走廊頁是一般合金、入口艙帶裝飾（文末修訂 R-7）。

## 2. 目的地準備的等待上限與等待提示

[Q9] 選項說明原文：「超過 5 分鐘自動結束這趟，提示「目的地準備逾時，這趟已取消」，門恢復一般開門；要再出發得重新關門，和自己關門取消一樣。等待時也會提示在等什麼、可以關門取消。代價：從投影艙出發的那種旅程要改 M7 的保護檔 HomeClosure，並新增一個結案原因（M8 原本規定不加），存檔不能再用 M8 版開。plan 寫好後會再請你確認改法。」

[Q24] 選項說明原文見第 0 節：HOME 列「只加提示，不設上限」。

### 2.1 適用範圍

| 列 | 5 分鐘上限（逾時取消） | 等待提示 | 來源 |
| --- | --- | --- | --- |
| 舊列，`Destination=UNIVERSE`，PREPARE 段中（M5§7.3） | 有 | 有 | [Q9] |
| 一般門列，`Destination=UNIVERSE`，PREPARE 段中（M8§5.1） | 有 | 有 | [Q9] |
| HOME 列，PREPARE 段中（M7§8、v1.6 B） | **沒有**，不自動取消、不加結案原因 | 有（2.5 的 HOME 類別） | [Q24] |
| SOURCE（M5§7.4、M8§5.2） | 沒有目的端等待，不適用 | 不適用 | — |
| RESOLVE、WAITING | 門是一般狀態，閘門不成立時不困人，不適用 | 不適用 | — |
| PASSAGE_READY | 已有 1200 ticks 的期限（M5§10.2），不適用 | 不適用 | — |
| SEALED | 不適用 | 不適用 | — |

HOME 列 PREPARE 的等待來源（讀碼，`collapse/HomePassage.java:387-434`）：
- 當站（B）的權威技術等待：projection ledger 或 catalog 有未確認的寫入（`entryCheck`，`:2049-2060`；`technicalWait`，`:418`、`:1978-1986`）；B 的核對是 UNKNOWN（B 的世界還沒 ready 或 B 一帶的 chunk 還沒載入，`HomeEndpointAuthority.inspectEntry`，`collapse/HomeEndpointAuthority.java:82`、`:86-87`）時同樣不提交 READY（`HomePassage.java:429`）。
- A 準備票：還沒取到、取到的那個 tick、還沒 FULL，或租期 200 ticks 內沒有 FULL 而由原艙票 owner 釋放、進 HOME_CHECK_WAIT（`leaseFull`，`:676-698`；`enterCheckWait`，`:750-757`）；取不到票時也進 HOME_CHECK_WAIT（`:681-683`）。
- A 的核對：FULL 之後 `checkRoot(false)` 是 UNKNOWN 時釋放票、自身退避 200→12000 ticks、進 HOME_CHECK_WAIT（`rootUnknown`，`:730-734`）。`checkRoot` 在 PREPARE 以 `requirePower=false` 呼叫（`:426`），所以不會回 LOW（`HomeEndpointAuthority.java:117`）；A 的電位在選定之後不是閘門（M7§8 :209）。
- 提交 PASSAGE_READY 被拒之後的退避（`state.backoff`，`:407-410`）：門交還一般開門（PAUSED），不送提示（2.5）。
- A 核對到 DISABLED、INVALID_STRUCTURE、DESTROYED、IDENTITY_MISMATCH 不是等待：通知 `HomeRootFence` 之後交 `HomeClosure` 收尾（`:432`、`:736-745`），照 M7。

### 2.2 計時（[D-1]）

- 只適用 2.1 有上限的兩種列。
- 單位：server tick（`server.getTicks()`），與既有 600 ticks WARN 相同（`CollapseService.java:255`、`HomePassage.java:214`）。正常 20 TPS 時 6000 ticks 約 5 分鐘；伺服器變慢時實際時間會更長（推論）。`/tick freeze` 不停止 server tick 的計數（原版推論）。
- 起點：PREPARE 段開始的 tick。舊列沿用 `Prepare.since`（`CollapseService.java:1328-1343`）；一般門列與 HOME 列在 `HomePassage.Row` 新增 `prepareSince`，在 `enterPrepare`（`:636`）設定、`leavePrepare`（`:653`）清除。HOME 列的 `prepareSince` 只供等待提示使用。
- 判定：同一個 PREPARE 段內，第一個滿足 `now − since ≥ 6000` 的 tick 就是逾時。
- 重新起算：離開 PREPARE（閘門失效退回 WAITING、推導回到 RESOLVE）之後再進入，是新的一段，重新從 0 計。
- 不持久化：計時只在記憶體。伺服器重啟之後，列停在 COLLAPSING，下一次進入 PREPARE 時重新起算（第 9 節；第 16 節 B.12 待使用者知悉）。
- PREPARE 段內一律計時，不分在等什麼：預載、玩家擋住修復或重做、entity storage、checkpoint、權威未確認、一般門列的當站權威技術等待（M8 D-32）、提交 PASSAGE_READY 失敗之後的退避（舊列 `readyPaused`、一般門列 `PAUSED`）、接管等待（4.2）都算。
- 上限不提供設定項，也不讀系統屬性；GameTest 以 testmod 的接點縮短（接點由 plan 定，只存在於 testmod），production 的常數由 JUnit 守。
- 與 600 ticks WARN 的關係：WARN 照舊（舊列從 PREPARE 段開始算，`CollapseService.java:747-752`；一般門列從第一次目的端等待算，`HomePassage.java:602-606`；HOME 列的技術等待，`:1978-1986`），不改字句、不改時點。逾時時另記一則 WARN（每個 PREPARE 段一則），帶 session、chamber、目的地與最後一次等待的原因。

### 2.3 逾時之後

每個 PREPARE 的 tick，在確認仍在 PREPARE（舊列由 `CollapsePhase.derive` 的閘門推導，`CollapseService.java:464-479`；一般門列由 `prepareStep` 的物理訊號，`HomePassage.java:620-622`）之後、推進目的端之前判斷逾時（[D-2]）。所以同一個 tick 閘門失效時先退回 WAITING，不逾時（2.6）。逾時而且「取消的退避」允許時，嘗試取消：
- 取消成立：結束這一趟，這個 tick 不再推進。
- 取消在寫出之前就被拒，或寫出失敗而 journal 還原成這個 tick 開頭讀到的列（舊列 `terminate` 回 REJECTED 或 RESTORED，`persistence/SessionRecoveryState.java:693-719`；一般門列新入口在核對時不 mint，或 `latchHomeClose` 回 REJECTED 或 RESTORED）：這個 tick 照常推進 PREPARE（門、等待、提交 READY 都照舊），取消依自己的 per-SID 退避（`CollapseBackoff`，200→12000 ticks）重試（2.4）。
- 寫出結果不明，journal 已不是這個 tick 開頭讀到的列（舊列 QUARANTINED、ROLL_FORWARD_PENDING；一般門列 ROLL_FORWARD_PENDING、QUARANTINED）：這個 tick 停止推進（不改門、不提交 READY），交給既有的收斂（技術席 M-5）。

**舊列**（[D-3]）：
1. 寫入前置比照參與者關門（`OriginDoors.terminateByDoor`，`collapse/OriginDoors.java:664-685`）：journal 沒有未 checked 的 authority、current＝flushed、在取消的退避期之外。取消用自己的退避，不共用 `terminateByDoor` 失敗時記的 `track.backoff`（`:677`、`CollapseService.java:1025-1028`）。
2. checked 終局：`journal.terminate(server, view, TerminalOrigin.PREPARE_TIMED_OUT)`。`TerminalOrigin` 新增這個值，`accepts` 與 `PREPARE_DOOR_CLOSED` 相同（PREPARE 中、全員已返還、lease 空、`Destination=UNIVERSE`，`persistence/SessionRecoveryState.java:595-608`）。這是記憶體內的參數，不寫入任何檔案。
3. 終局確認之後，依序：設原艙 Controller 的 latch（`OriginDoors.latchRearm`，`:691-697`；M7 v1.6 A 上鎖事件新增第 5 種，第 15 節）→ `CollapseService.terminated`（釋放 runtime、來源與目的世界的票，`:1016-1022`）→ 原艙門排入 `OPEN_AFTER_TERMINAL`（`OriginDoors.openDoor`，`:730-732`，一般開門）→ 刷新 Controller → 對在線參與者送「目的地準備逾時，這趟已取消」（`m9.prepare_timed_out`，比照 `notifyParticipants`，`CollapseService.java:1085-1090`）。
4. 目的端已完成的 RESOLVE（allocation、catalog、物化、discovery）與已寫的投影都保留，比照參與者關門（M5§7.3 :466）。

**一般門列**（[D-4]）：
1. `HomePassage` 在逾時時呼叫 T4 檔 `HomeClosure` 的新入口 `onPrepareTimedOut(server, row, observedAt)`（第 12 節）。
2. 新入口在該 SID 的 session operation guard 內核對：列 settled、沒有排隊的原艙根事件、RecordVersion 3、Explore 已選一般門、`Destination=UNIVERSE`、COLLAPSING、全員 Returned、lease 空、CloseIntent＝NONE、StopReason 空、不是 SEALED、`observedAt` 等於當下的 game time。
3. 通過就 mint `Close(PREPARE_TIMEOUT, observedAt, DoorGoal.OPEN, PrepareTimedOut(observedAt))`，經既有的 `latch`（`collapse/HomeClosure.java:330-345`）checked 凍結，之後沿 M7§5.3 的交接收尾（`converge`，`:375-436`）：上鎖事件 4 的 B latch（`:407`）→ 改 B 門為一般開門（OPEN）→ 原生 checkpoint → 單 SID 收據 → checked 移除。
4. 結案提示：`notifyClosed`（`:358-368`）新增分支，原因為 `PREPARE_TIMEOUT` 時對 cohort 中在線、不在 Crossed 的參與者（此時全部）送 `m9.prepare_timed_out`。寫出是 roll-forward 待確認時，沿 M7 T7-2 在列 checked 之後補送一次（`noticeAfterConfirmed`，`:348-352`）。
5. CloseIntent 凍結之後，`HomePassage` 交 HomeClosure 收尾，不再推進（既有 `yieldToClosure`，`HomePassage.java:242-245`）。

兩種列共通：
- 門恢復一般開門，不是關門（[Q9] 選項說明原文：「門恢復一般開門」）。參與者關門的終局則照舊關門（M5§7.3 :466；M7§9.2 的 `CLOSE_IF_CLEAR_ELSE_OPEN`），兩者不同。
- 要再出發得有玩家親手由開切成關（[Q9] 選項說明原文：「要再出發得重新關門，和自己關門取消一樣」）。舊列參與者自己關門取消本來就上鎖（M7 v1.6 A 上鎖事件 1，`S7:425`），所以舊列逾時也上鎖；一般門列的逾時在事件 4 之內。門是開著的，所以實際上一定要有人關門；latch 另外擋住「門被指令或其他 mod 關上」的情況。
- 不重抽、不換目的地；下一趟重新出發，重新抽候選。

### 2.4 取消寫不出去

- 舊列：`terminate` 回 REJECTED／RESTORED 時，記 WARN（同 SID、同原因一則），取消的退避記一次失敗，這個 tick 照常推進（2.3）。QUARANTINED／ROLL_FORWARD_PENDING 交 H3 的收斂，這個 tick 停止推進：
  - 收斂成移除，而且同一個 server instance 記得這個 SID 的取消是逾時發起的：視同取消已成立，補設原艙 latch（Controller 所在 chunk 已載入時；未載入時在系統套用改門之前補設，比照 M7 v1.6 A 事件 1、2 的寫法），門由既有的無主量子膜正規化改成一般開門（M5§10.6 :679，`ChamberPowerCoordinator.java:134`）（[D-29]）。不補送提示（推論：那時已沒有 runtime 與 track）。
  - 重啟之後才收斂成移除：記憶體的「逾時發起」已遺失，不設 latch，門照無主量子膜正規化改一般開門；列入第 14 節（比照 M7 v1.6 A 事件 1 的已知 crash 窗口）。
  - 收斂回 COLLAPSING：照第一列，重新進 PREPARE 時從 0 計。
- 一般門列：`latch` 沒有 checked 時不改門，記 WARN（沿 `HomeClosure.warn` 的去重）。REJECTED／RESTORED 時 `HomePassage` 的取消退避記一次失敗、照常推進；roll-forward 待確認的，這個 tick 停止推進，確認之後由 HomeClosure 收尾並補送提示（2.3 第 4 點）。
- 退避期間這趟照常準備（2.3）：若在取消成功之前已提交 PASSAGE_READY，這趟照常走完，逾時不再適用（PASSAGE_READY 不在 2.1 的範圍）。
- journal 進入 `pendingRestartRequired`（M8§7.4 情況二）時，所有 checked 寫入都失敗，取消也一樣，直到重啟；重啟後計時重新起算（第 9 節）。這是既有的凍結窗口，列入第 14 節。

### 2.5 等待提示（[D-6]、[D-28]）

- 對象：原參與者中在線、存活、非旁觀、位於出發艙所在世界、bbox 完整在出發艙 interior 內的人（舊列 `CollapseService.inside`，`:1031-1043`；一般門列與 HOME 列 `HomePassage.inside(row)`，`:2063`）。艙外的參與者不送。
- 時機：PREPARE 段開始後滿 200 ticks（約 10 秒）時，若還沒有準備完成並提交 PASSAGE_READY，送第一則；之後同一段內每 200 ticks 送一則，內容依當下最近一次的等待類別。HOME 列同樣（[Q24]），但沒有逾時。
- 只在 PREPARE 擁有出發艙門時送：舊列 `OriginDoors.door` 的 `owns`（`:396-397`）；一般門列與 HOME 列 `HomePassage.owns(state, now)`（`:1657-1659`，不在暫停、沒有待重試的封存、不在 READY 被拒的退避）。提交 PASSAGE_READY 失敗之後的退避期間，門交還一般開門，關門不會取消這趟，所以不送（避免提示說錯）。送出的時點以段開始的 tick 為基準、每 200 ticks 一個；時點落在不擁有門的期間就跳過那一則、不補送，退避結束之後從下一個時點照常送（[D-6]，v1.2 補明）。
- 舊列與一般門列的等待類別（`DestinationPreparer` 的 `Step.Waiting` 與 `Readiness.Waiting` 加一個類別欄位，舊的字串照舊給 WARN；一般門列的當站權威技術等待另歸類）：

  | 類別 | 等待來源（讀碼，`collapse/DestinationPreparer.java`） | key |
  | --- | --- | --- |
  | LOADING | 預載未 FULL（`:312`、兩個呼叫端的 preload 分支）、投影 Controller 位置的 chunk 不是 FULL（`:210`）、entity storage 未載入（`:237`）、寫入器 `NOT_LOADED`（`:378`、`:384-387`）、checkpoint 未就緒（`:264`） | `message.quantumchamber.m9.prepare_wait.loading` |
  | OCCUPIED | 寫入器 `BLOCKED_BY_PLAYER`（重做與修復時有人站在要寫的格上，`:384-387`；含接管之後的修復，4.4） | `…m9.prepare_wait.occupied` |
  | CONFIRMING | projection ledger 未確認（`:198`）、READY 前的權威未確認（`:320`、`:340`）、EXISTING 重驗等待（`:333`）；一般門列的當站權威技術等待（`HomePassage.prepareStep` 的 `WAIT`，`:620-628`）；接管判定時 chamber registry 或 journal 讀不到、或那座舊艙有未確認的寫入（4.2「要等」的後兩種） | `…m9.prepare_wait.confirming` |
  | UNSTABLE | 不變量 cell 一直被改動（`:368`） | `…m9.prepare_wait.unstable` |
  | TAKEOVER | 接管要等舊艙的旅程結束：舊艙還有永久封存以外的列、runtime、暫占或走廊 reservation（4.2「要等」的第一種） | `…m9.prepare_wait.takeover` |

- HOME 列的等待類別（[D-28]，只在 `HomePassage` 內以它已算出的結果分類，不讀 T4 檔的狀態）：

  | 類別 | 這個 tick 的條件（讀碼，`collapse/HomePassage.java`） | key |
  | --- | --- | --- |
  | CONFIRMING | B 的核對 `check.status()` 不是 VALID（技術等待或 UNKNOWN，`:417-418`、`:429`） | `…m9.prepare_wait.confirming` |
  | ROOT | B 的核對是 VALID，而 A 準備票還沒 FULL（`leaseFull` 回 false，`:425`），或這個 tick 進了或停在 HOME_CHECK_WAIT（`checkWaiting`，`:750-757`），或 A 的核對是 UNKNOWN（`rootUnknown`，`:431`） | `message.quantumchamber.m9.home_wait.root` |

  分類只用 `HomePassage` 既有的 `entryCheck`、`leaseFull`、`checkWaiting` 與 `checkRoot` 的結果；`HomeRootTickets` 只用 `HomePassage` 已在呼叫的 public `acquire`、`full`、`close`（`:667-669` 的說明），不新增它的方法，也不改 `HomeClosure`、`HomeRootFence`（讀碼核對；第 12 節）。
- 字句草案見第 10 節。每則都帶「關門可以取消這趟」：HOME 列 PREPARE 期間參與者關門是 `PARTICIPANT_CLOSED` 的結案（M7 v1.6 B、`HomeClosure.participantClose`），字句同樣成立。
- 提示只送出、不寫任何狀態；送不出時只記 DEBUG（比照 `M7HomeFeedback.actionbar`，`chamber/M7HomeFeedback.java:107`）。

### 2.6 與其他事件的關係

- 參與者關門與逾時同一個 tick：先到者成立。舊列：玩家的開關門在互動當下處理，逾時在塌縮流程的 END tick 處理；兩者都經 checked 終局，後到的看到列已不在而被拒（推論：`terminate` 的 CAS，`SessionRecoveryState.java:699-703`）。一般門列：兩者都在同 SID 的 guard 內 mint，後到的看到 CloseIntent 已不是 NONE 而不 mint（`collapse/HomeClosure.java:184`，新入口比照）。只有成立的那一個的門目標與提示生效。
- 閘門失效（斷電、結構失效）先於逾時：照 M5§7.3 :458-463 退回 WAITING，計時結束；之後原參與者走出再走進艙就開始新的一段。
- 進入 SEALED（目的端失敗）先於逾時：照舊封存，計時結束。
- 一般門列：準備完成、提交被拒而在退避等待（PAUSED）時到期，而當站權威已是會封存的失效（當站 B 的端點身分紀錄、投影 ledger 或 catalog 不合法或損壞，或讀不到而不是未確認的寫入；也就是退避結束後 `prepareStep` 的權威判斷就會封存）：這個 tick 不取消；之後每個 tick 再判斷，退避結束時由既有規則封存、走既有的解除路徑（2026-12-12 使用者裁示「先等封存、這次不逾時（建議）」，原文見 M9 note）。理由：逾時取消的收尾（`HomeClosure.converge`）要求當站 B 是 exact 合法投影，權威失效期間取消收不了尾、整座艙會一直被佔用。
- 600 ticks WARN、M8 R-1 的 entity storage 等待、M5§9.2 的等人規則都不變；舊列與一般門列的它們現在受 5 分鐘上限約束。HOME 列不受上限約束（[Q24]）。

## 3. 出發被拒的提示

[Q10] 選項說明原文：「被拒時，在艙內參與者的畫面下方顯示原因，例如「有參與者還在另一趟旅程中」「走廊容量已滿，稍後再試」，同一原因約每 10 秒重送一次。只讀狀態、不改出發邏輯；M9 spec 會改寫 M8 的提示表。」

### 3.1 定義與範圍

- 只適用供電協調呼叫 `start` 的路徑：原艙 `reconcile`（`chamber/ChamberPowerCoordinator.java:264-272`）與投影艙 `startEntry`（`:344-354`）。也就是資格預覽已通過（艙內全員有 QuantumState、門關、結構完整、有電），`start` 回 `REJECTED`、比較器 7。
- 不適用：預覽沒有通過（比較器依預覽的狀態，沿用既有 Controller 字句）、latch 或重試記號（比較器 3）、BUSY（比較器 11，既有 `m7.chamber_busy` 在關門時提示）、Dead Chamber 與未核實（比較器 0，既有 `m8.dead_chamber`／`m7.entry_unverified`）、點 HOME 門時的 A 檢查（既有 `m7.root_*`）。

### 3.2 原因分類（[D-7]）

| 拒絕點（讀碼） | 類別 | key |
| --- | --- | --- |
| 原艙 `startClaimed` 的 `participantsAvailable`（`superposition/SuperpositionSessionManager.java:1334`）；投影艙 `homeEntryCheck` 的 `participantsAvailable`（`:543`） | PARTICIPANT_BUSY | `message.quantumchamber.m9.start_rejected.participant_busy` |
| `checkpointCapable`（`:1337`、`:515`） | PLATFORM_UNSUPPORTED | `…m9.start_rejected.platform_unsupported` |
| 凍結候選 context 失敗：`/reload` 進行中或失敗、discovery／entropy 讀不到、legacy 列待清理（`:1339-1341`；投影艙 `admitHomeStart` 的 `freezeCandidateContext`，`:616-619`） | DATA_UNAVAILABLE | `…m9.start_rejected.data_unavailable` |
| 走廊容量：`reserveInitial` 被拒（`:1344-1346`）；投影艙 `reserveHomeInitial` 被拒（`:621`） | CORRIDOR_FULL | `…m9.start_rejected.corridor_full` |
| journal 不健康（投影艙 `homeEntryCheck` 的 `requireHealthy`，`:536`）；初始 ARMING 寫出前失敗而放棄（`abandonInitial` 成立，`:1359`）；投影艙 `admitHome` 未 checked 而且沒有殘留（`:637-643`） | JOURNAL_UNAVAILABLE | `…m9.start_rejected.journal_unavailable` |
| 其餘：暫占取得失敗、requested 與預覽不符、latch／重試記號／`activationBlocked`、即時電位、端點未核實（都是同一個 tick 內的競態，協調器下一次刷新就顯示真正的狀態）；ARMING 寫出結果不明（回 STAGING，不是 REJECTED） | 不提示 | — |

- 投影艙的 `homeEntryCheck`（`:534-550`）與 `admitHomeStart` 的第一個 try（`:615-626`）目前把多個原因合成 null 或同一個 catch；改成分別回報原因，**回傳值、副作用與判斷次序不變**（[D-7]）。

### 3.3 送出規則

- 對象：這次 `start` 收到的 `participantUuids`（資格預覽選出的艙內全員）中在線的人。
- 去重：以 Controller 所在維度 key＋座標為 key，記「上一則的類別」與「送出的 server tick」。下列任一成立時送出並更新紀錄：沒有紀錄；類別和上一則不同；距上一則 ≥ 200 ticks。協調器每 20 ticks 刷新一次（`ChamberControllerBlock.java:28`），所以同一原因實際約每 10 秒一則。
- 清除：同一座 Controller 的 `start` 回 `REJECTED` 以外的結果、或這次刷新沒有走到 `start` 時，清掉該 key 的紀錄；`SERVER_STOPPED` 時全部清空。紀錄不持久化。
- 原因的傳遞：`SuperpositionSessionManager` 在 `start`／`startHome` 回 `REJECTED` 的同一步記下原因；`ChamberSessionGateway` 新增讀一次的查詢 `consumeStartRejection(world, controller)`（預設回空；比照 `consumeClosedDoorNotice`，`chamber/ChamberSessionGateway.java:53`），協調器在 `start` 回來之後立刻呼叫。`StartResult` enum 不改。testmod 若以鉤子取代 `start`（例如攔 `entryStart`，`ChamberPowerCoordinator.java:358-361`），查詢回空、不提示。
- **經 Controller 關門**（[D-27]，技術席 I-3）：玩家點 Controller 關門時，門切換的延後刷新在 `WorldChamberDoorAdapter.toggle` 的 `deferActivation` 結束時同步執行（`ChamberPowerCoordinator.java:390-401`），比 `ChamberControllerBlock.onUse` 送艙體字句（`:96-109`）早。所以：
  - 協調器把這次被拒的類別連同 server tick 記在 3.3 的去重紀錄上（不論這次是否因去重而沒有送出），並記下這個 tick 實際送出的對象（只在記憶體，下一個 tick 就不再查）。
  - `onUse` 在 `consumeClosedDoorNotice`（`:95`）之後、艙體字句之前，查這座 Controller 在**同一個 server tick** 的被拒類別；有就不送艙體字句（例如「條件已齊，等待啟動。」），而且只在這位玩家不在協調器這個 tick 已送出的對象之內時，對他送該類別的 key。所以點 Controller 的人在這個 tick 恰收到一則被拒提示：他是艙內參與者時由協調器送，他在艙外或去重沒有送時由 `onUse` 送（v1.1 技術席 T-M5）。
  - 這次個別送出不更新去重紀錄的送出時間（推論：不改其他參與者的重送節奏）。
  - 經 bulkhead 關門時，`QuantumBulkheadBlock.onUse` 不送艙體字句（`chamber/QuantumBulkheadBlock.java:160-167`），沒有蓋掉的問題，不改。
  - 這是外觀上的字句選擇，不改 `start`、比較器或任何狀態。

### 3.4 只讀保證

- 不改 `start`／`startHome` 的回傳、比較器、registry、journal、方塊、暫占或走廊。
- 提示的計算與送出丟出例外時接住，只記 DEBUG，不影響協調的結果（比照 `M7HomeFeedback.actionbar`）。
- 不新增會改狀態的查詢手勢；Controller 普通右鍵與蹲下維護手勢不變（研究稿引 `G:264`、`G:292-296`）。

## 4. 原地重建：新艙接管舊外殼

[Q11] 選項說明原文：「到了舊外殼，它就變成新艙在那個宇宙的投影艙，可以再出發、回家。艙內東西保留；有人站在裡面就等他離開（照修復規則，不會壓死人）。只接管原艙已拆除、沒有進行中旅程的舊外殼。代價：投影紀錄檔升版，存檔不能再用 M8 版開；不碰保護檔。」

補充裁示（選項說明原文）：
- [Q17]「照舊封存，說明要原位重建（建議）」：「這趟照現在的規則進入永久封存，不覆寫舊外殼；README 與伺服器的解除提示寫明「要原地重建，請用同一位置、同一朝向」。不新增結案原因，也不再多碰保護檔。」
- [Q18]「封存的舊紀錄不算（建議）」：「已確認的永久封存紀錄不算進行中；只要舊艙沒有其他還在跑的旅程，就可以接管。還在跑的旅程（例如有人在走廊或通道）仍要等它結束，這段等待算在 5 分鐘上限內。」
- [Q19]「照修復規則（建議）」：「只有站在要修的外殼、Controller、門的格子上的人會讓接管等待；站在艙內的人不受影響，接管之後就能用這座投影艙回到新原艙。」

### 4.1 現況（讀碼）

- 拆除時 registry 直接刪除紀錄（`chamber/ChamberRegistry.java:119-129`）；同位置重建時 `findOrigin` 找不到，`registerOrigin` 給新 UUID（`:27-52`）。
- 新艙抽到舊艙留有投影的 EXISTING 宇宙時，`DestinationPreparer.project`：ledger 沒有新艙的紀錄，目的地 Controller 位置已有舊外殼的 Controller → `PROJECTION_CONFLICT`（`collapse/DestinationPreparer.java:203-212`）；Controller 不在時，與另一座艙的 COMPLETE 投影相交也 → `PROJECTION_CONFLICT`（`:215-219`）。永久封存（`collapse/SealedReason.java:11`）。
- 保護索引的 `uniqueSite` 在同一個 Controller 位置有兩筆紀錄時回空（`collapse/ProjectionProtectionIndex.java:288-296`），`HomeEndpointAuthority.existingEntry`／`inspectEntry` 因此判為未核實（`collapse/HomeEndpointAuthority.java:43-57`、`:71`）。
- 保護索引只有「加入或前進」的更新入口（`confirmed`，`ProjectionProtectionIndex.java:227-242`；`Snapshot.with`，`:411-419`），開服時由已確認的 ledger 建立（`load`，`:194-215`）；投影 ledger 的 checked 寫入失敗走 roll-forward，`current` 保留新內容、標為未確認（`collapse/CollapseAuthorities.java:1086-1118`），收斂時（`convergeIfNeeded`，`:905-918`）不會通知索引。
- 推論：既有存檔可能已有「已拆除艙的 PENDING 紀錄（Controller 沒寫成）＋新艙在同一位置的紀錄」，新艙在那裡的投影因 `uniqueSite` 不唯一而永遠未核實（`conflict` 只看 COMPLETE，`DestinationPreparer.java:411-414`）。

### 4.2 接管的條件（[D-8]、[D-9]）

在目的宇宙，與本艙要寫的投影**同一位置**（1.1）的、**其他艙**的、狀態不是 SUPERSEDED 的已確認 ledger 紀錄（PENDING 或 COMPLETE），逐一判定：

| 判定 | 條件 | 結果 |
| --- | --- | --- |
| 可接管 | chamber registry 健康，而且沒有那個 UUID 的紀錄或紀錄是 destroyed（`HomeEndpointAuthority.rootRecord`＝DEAD，`:126-134`）；**而且**那個 UUID 沒有進行中的旅程：journal 健康、沒有任何未確認的寫入（pending）、沒有它的 runtime 或暫占，而且它在 current 與 flushed 的每一列都已 checked、相同、不在隔離或 roll-forward、沒有走廊 reservation，並且都是永久原因的 SEALED；沒有任何列也算（比照 `permanentlySealedOnly` 的條件，`superposition/SuperpositionSessionManager.java:359-372`，但「沒有列」也成立） | 接管 |
| 要等（TAKEOVER） | 舊艙已拆除，但還有永久封存以外的列、runtime、暫占或走廊 reservation | 技術等待，類別 TAKEOVER（計入 5 分鐘上限，[Q18]），下一個 tick 再判斷 |
| 要等（CONFIRMING） | chamber registry 或 journal 讀不到；或那座舊艙有未確認的寫入（pending、roll-forward、隔離） | 技術等待，類別 CONFIRMING（計入 5 分鐘上限），下一個 tick 再判斷（規格席 M-3） |
| 衝突 | 舊 UUID 仍在 registry 登記為 ORIGIN（未 destroyed） | `PROJECTION_CONFLICT`（防禦；推論不可達，見 4.6） |

- 「沒有進行中旅程」依 [Q18] 讀成「沒有永久封存以外的列」：已解除的永久封存列照 M7 v1.6 D 留在熱 journal（[Ctl-1]），它們不會再推進，也沒有門權威（M7 v1.6 D :507；本文 4.5），不算進行中的旅程（[D-9]）。
- 只有同一位置才接管。位置或朝向不同、只是相交的舊外殼（COMPLETE），依 [Q17] 照舊 `PROJECTION_CONFLICT` 永久封存，不覆寫；README 與解除提示寫明要同一位置、同一朝向重建（4.8）。
- 本艙自己在這個宇宙已有紀錄時，同一位置其他艙的紀錄也照上表處理（處理 4.1 最後一點的既有不唯一）。

### 4.3 接管的步驟

`DestinationPreparer.project`（`:188-299`）在「projection ledger 未確認的寫入」與讀取失敗的檢查（`:195-202`）之後、實體交叉檢查（`:203-214`）之前，新增第 0～4 步：

0. **site 對齊**（[D-25]，技術席 C-1）：以已確認的 ledger（`CollapseAuthorities.confirmedProjections`，`:540-547`）中與目標同一位置的全部紀錄，呼叫保護索引的新入口 `reconcileSite`：同一個 snapshot 替換中，移除索引裡同一位置的全部紀錄，再登記其中狀態不是 SUPERSEDED 的紀錄。冪等：索引已一致時不建立新的 snapshot。每次呼叫 `project` 都做（只看同一位置，不碰其他位置）；ledger 不健康時不做（照既有閘門，`:200-202` 已先回 SEALED）。
1. 查已確認的 ledger 中同一位置、**其他艙**、非 SUPERSEDED 的紀錄。沒有就跳到第 5 步。
2. 依 4.2 判定。有任何一筆「衝突」就 `PROJECTION_CONFLICT`；否則有任何一筆「要等」就回 `Step.Waiting`（TAKEOVER 優先於 CONFIRMING）；全部「可接管」才做第 3 步。
3. **接管寫入**：以**一筆** checked 寫入（`CollapseAuthorities` 新增的接管寫入，[D-8]；先過同一個閘門 `gate(projection)`，再走既有的 `checkedWrite`，所以結果的分類與 `writeProjection` 相同，第 4 步依它分類）：
   - 把這些紀錄改成 SUPERSEDED，記下 `SupersededBy`＝本艙 UUID；
   - 本艙在這個宇宙的紀錄**一律成為 COMPLETE**：沒有紀錄時追加 COMPLETE（位置等於目標位置）；已有 PENDING 時前進為 COMPLETE（技術席 M-1 的 (a)）；已是 COMPLETE 時不改（[Ctl-fix1-2]）。
4. 接管寫入的結果：
   - **確認**（WRITTEN）：再做一次第 0 步（索引移除被接管者、登記本艙的 COMPLETE，外殼格立即受本艙保護）；把（本艙 UUID, 宇宙 UUID）加入「接管後還沒 checkpoint」的記號（[D-42]，v1.1 技術席 T-I1，[Ctl-fix2-1]）；然後**重新讀 `known`**（`authorities.projection(本艙, 宇宙)`，此時是 FOUND／COMPLETE）（[D-26]，技術席 I-1）；接著照第 5 步。
   - **未確認的閘門**（寫入前 ledger 已是 UNCONFIRMED）：`Step.Waiting`（CONFIRMING）。
   - **WRITE_FAILED**（atomic move 或讀回失敗；roll-forward：`current` 保留接管後的內容、標為未確認，`CollapseAuthorities.java:1107-1118`）：以結果帶的原因 SEALED（`PROJECTION_FAILED`，可重試），比照既有 PENDING 寫入失敗（`DestinationPreparer.java:222-224`）。**同樣把（本艙 UUID, 宇宙 UUID）加入「接管後還沒 checkpoint」的記號**（[D-42]，v1.2 技術席 T2-I1）：`current` 已含接管的內容，之後只會收斂成它；本艙重試時 `known` 已是 FOUND／COMPLETE、不會再做接管寫入，沒有這一步就不會有記號，修復寫 0 格時會依 `:246-249` 不 checkpoint 就 READY。索引不動。之後 ledger 由既有的收斂與退避確認（`convergeIfNeeded`）。本艙重試時第 0 步以確認後的 ledger 對齊索引（移除被接管者、登記本艙），第 1 步已沒有其他艙的紀錄，`known` 是 FOUND／COMPLETE，不會走到實體交叉檢查或 `conflict` 的 `PROJECTION_CONFLICT`；修復寫 0 格時因記號而 checkpoint（第 9 節、V14 (5)）。
   - **CORRUPT／UNREADABLE**：以結果帶的原因 SEALED（同既有）。
   - **哪些結果要設記號**（讀碼，`CollapseAuthorities.java:585-608`、`:1086-1118`；v1.2 技術席 T2-I1）：判準是「接管的內容有沒有進了 ledger 的 `current`」。WRITTEN（`current`＝`confirmed`＝接管內容）與 WRITE_FAILED（roll-forward，`current` 保留接管內容）要設。寫入之前就被拒的不設，因為 `current` 沒有接管內容：閘門回 UNCONFIRMED、CORRUPT、UNREADABLE（`gate`，`:589-590`）；前置判斷回 CORRUPT（[D-30] 與上限，7.1）；檔案在寫入前已不存在而回 CORRUPT（`checkedWrite` 的 `markLost`，`:1086-1090`）。這些情況之後若接管成立，必定再經一次接管寫入，那一次 WRITTEN 或 WRITE_FAILED 時設。設了而最後沒有收斂、或重啟遺失，只是多一次 checkpoint 或照 [D-42] 的重啟理由處理。
5. 之後照既有步驟：
   - `known` 是 ABSENT 時的實體交叉檢查（`:203-214`）只在「沒有發生接管、同一位置也沒有其他艙的紀錄」時才會走到（接管成立時 `known` 已是 FOUND）。
   - `conflict(index.intersecting(...))`（`:215-219`）以對齊後的索引判斷。
   - `writeProjection(PENDING)` 對 COMPLETE 回 `ALREADY_COMPLETE` → 修復（REPAIR，`writeMode`，`:402-407`）：只寫與目標不同的外殼、Controller 與門格，不碰 interior（`ProjectionWriter.targets`，`collapse/ProjectionWriter.java:162-184`）；寫了任何一格就先 checkpoint 才準備完成（`DestinationPreparer.java:246-299`）。**修復寫 0 格時**，既有的捷徑（`session.uncheckpointed` 為假就不 checkpoint，`:246-249`）在（本艙, 宇宙）有「接管後還沒 checkpoint」的記號時不適用：照 `session.uncheckpointed` 為真的路徑走 `:262` 之後的 checkpoint、再驗與驗證；驗證寫 0 格（`:289` 清 `session.uncheckpointed` 的同一點）時清除記號（[D-42]）。記號在接管寫入 WRITTEN 或 WRITE_FAILED 時設（第 4 步），所以同一個 server instance 內，接管之後的第一次 READY 之前一定有一次 checkpoint，COMPLETE 不會早於存下的方塊；重啟之後照 [D-42] 的重啟理由（第 9 節）。修復不是第一次寫入，`ProjectionWriter.arriving`（`:124-126`）為假，**不走 M8 R-1 的第一次出現**：不交給 `ProjectionArrival`、不致死、不移除實體；寫入器只在非旁觀玩家的 bbox 與「這次要寫的格」相交時等待（`:140-143`）。

### 4.4 接管之後

- **艙內東西保留**（[Q11]、[Q19]）：接管後一律是修復，修復不碰 interior（`ProjectionWriter.targets` 在 REPAIR 只列不變量 cell）。這對被接管者有 COMPLETE、只有 PENDING、Controller 在或不在，四種情況都成立（[Ctl-fix1-2]）：

  | 被接管者 | 舊外殼的 Controller | 接管寫入之後的 ledger | 方塊的結果 | 玩家的結果 |
  | --- | --- | --- | --- | --- |
  | 有 COMPLETE | 在 | X→SUPERSEDED；Y 追加或前進為 COMPLETE | 只補與目標不同的外殼、Controller、門格（含 M9 的 `panel`；外殼目標是合金，舊的基岩外殼格在這次修復換成合金，6.1.6）；艙內與容器不變 | 站在艙內的人不受影響；站在要補的格上的人讓修復等待（OCCUPIED），不受傷 |
  | 有 COMPLETE | 不在（例如被指令移除） | 同上 | 補上 Controller（新的 block entity）與其他不同的格；艙內不變 | 同上 |
  | 只有 PENDING | 在（舊艙的第一次寫入做過，COMPLETE 沒寫成） | X→SUPERSEDED；Y 追加 COMPLETE | 同第一列；艙內保留舊艙第一次寫入之後留下的東西 | 同上 |
  | 只有 PENDING | 不在（舊艙的第一次寫入沒做或沒寫完） | 同上 | 外殼、Controller、門寫在原地的方塊上；**艙內不清空**：原本的地形或殘留方塊照留（第 14 節） | 同上；不走第一次出現，沒有人死亡，非玩家實體不移除（寫在它們身上的格照 M5§9.2 :552 交原版處理） |

  「只有 PENDING」的兩列，Y 的紀錄在方塊寫出之前就是 COMPLETE，外殼格從接管寫入確認起就受保護；同一個 server instance 內，READY 之前一定有一次 checkpoint：修復寫了格就照既有規則 checkpoint，寫 0 格也因「接管後還沒 checkpoint」的記號而 checkpoint（4.3 第 4、5 步、[D-42]；接管寫入 WRITE_FAILED、收斂之後重試的那條路也一樣，v1.2 技術席 T2-I1）。這改變了 M5 的「COMPLETE＝方塊、驗證與 checkpoint 都已完成」（`S5:319`、`S5:546`），見第 15 節。
  - 為什麼寫 0 格也要 checkpoint（v1.1 技術席 T-I1，推論）：被接管者只有 PENDING 時，它第一次寫入的方塊（或協調器在接管之後補的外殼與外觀屬性）可能還沒存檔；Y 的修復因方塊已符合目標而寫 0 格，若照既有捷徑直接 READY，之後當機會回到沒有艙的地形，而 ledger 已是 Y 的 COMPLETE、跨越者的存檔位置在艙門口。被接管者有 COMPLETE 時，它的方塊已由它自己的 checkpoint 存下，記號只讓 Y 多做一次 checkpoint（為了規則單純，所有接管一律適用）。
- **到達者落在門口**：跨越者落在目的投影艙門口的同 XYZ（M5§10.3、§10.4），那一格是修復寫成的開門；艙內殘留的方塊不會讓到達者落進方塊（推論；門外一格的地形照一般投影，不調整 Y，M7 v1.6 E :521）。
- **舊外殼的 Controller block entity**：不重建、不清（修復只在方塊不同時寫；比對見 [D-18]）。上面若留著下列記號，新艙第一次從那座投影艙出發前要有人親手開關一次門（推論；第 14 節，技術席 M-8）：
  - M7 的 B latch `RearmRequiresPlayerClose`（`chamber/ChamberControllerBlockEntity.java:154`）；
  - M7 時期的重試記號 `CandidateRetryRequiresLow`（`:153`）；
  - 門交易故障的 `ActivationBlocked`（`:152`；要一次成功的開關門，`ChamberControllerBlock.java:88-90`）。
- **再出發、回家**：site 對齊之後 `uniqueSite` 只回本艙的紀錄，`inspectEntry` 以本艙的端點核對，`resolveEntry` 核對本艙的 registry 紀錄（`HomeEndpointAuthority.java:25-27`、`:43-57`），所以它是已核實的投影艙（推論）：可以依 M8§2 出發，經 HOME 門回到新原艙（同座標）。
- **困在舊外殼裡的人**：接管之前，那座外殼是 Dead Chamber（B1）或永久封存仍佔住（B7），不能出發（M8 第 6 節、M7 v1.6 E :526）。新艙的旅程在那裡接管之後，等這趟收尾（同艙一次一趟，期間該投影艙是 BUSY），他們就能用這座投影艙出發，選 HOME 門回到新原艙（[Q19] 所選說明「接管之後就能用這座投影艙回到新原艙」）。新艙沒有去那個宇宙之前，那裡仍是 Dead Chamber。
- **Dead Chamber 判定**：`HomeEndpointAuthority.deadChamber`（`:33-35`）在接管後對這座外殼回 false（端點已是本艙、本艙已登記）；舊艙其他沒被接管的外殼照舊是 Dead Chamber。
- **接管成立後這趟被取消**：接管寫入已確認、修復與 checkpoint 之前，這趟因關門、逾時或閘門失效而結束：ledger 已是本艙的 COMPLETE（不回復）；外殼完整時那座艙就是本艙的已核實投影，不完整時未核實，本艙下次去那個宇宙時修復（1.5.3 的 B8）。「接管後還沒 checkpoint」的記號跟著（本艙, 宇宙），不跟著這一趟：同一個 server instance 裡本艙的下一趟（新 SID，不論從原艙或經一般門出發），或同一趟在接管寫入 WRITE_FAILED、收斂之後的重試（同一個 SID）到這裡時，修復寫 0 格也照樣 checkpoint（[D-42]）。

### 4.5 被接管的舊艙的列對外殼沒有門權威（[D-12]）

舊艙只剩永久封存列時才會被接管（4.2）。這些列若以那座外殼為 Entry（M7／M8 的 HOME 或一般門列），接管之後：
- `OriginDoors.homeSessionAt`（`collapse/OriginDoors.java:520-529`）只回「其 chamber 等於該位置目前擁有者」的列（擁有者＝`uniqueSite` 的紀錄的 chamber）。其他列對這扇門視為無主，不攔截開關門。
- `HomePassage` 對這些列不做任何門的動作：開服門正規化（`startupDoor`，`:1618-1627`）、開服封存關門（`startupSealedDoor`，`:1740-1752`）、進入 SEALED 的關門（`sealedDoor`，`:1755-1778`）與 PREPARE／PASSAGE 的門，都先核對擁有者。
- `SuperpositionSessionManager.exploreTrip`（`:449-454`）同樣只看擁有者的列（只影響 Controller 字句的選擇）。`localPresence`（`:161-190`）已經以 `entryChamber` 篩選，不改；所以被接管的外殼以新擁有者的列判斷 presence，不再受舊艙永久封存列影響（取代 M7 v1.6 E :526 在這種外殼上的效果，第 15 節）。
- 比照 M7 v1.6 D 的座標門權威（`S7:507`）；擁有者讀不到時（索引退化、未核實）維持既有行為。
- 接管寫入未確認、還沒對齊索引的期間（4.3 第 4 步 WRITE_FAILED 之後），擁有者仍是舊艙；那段期間舊艙的列沒有在推進（永久封存），新艙這趟已封存，不會互相改門（推論；第 14 節）。

### 4.6 競爭

- 兩座活著的艙不會有同一位置：registry 拒絕相交的原艙登記（`ChamberRegistry.java:37-43`），而投影位置就是原艙的位置與朝向（M8§5.3 :284）。所以同一個舊外殼只可能被「同一位置上目前唯一的那座新艙」接管（推論）。
- 同一座艙同時只有一趟旅程（M8 第 6 節）；接管寫入在 server thread、單一 checked 寫入完成。先確認的寫入成立；之後的嘗試看到同一位置已是活著的艙的紀錄，判為「衝突」（防禦）。
- 連續重建（新艙也被拆掉，又在原地重建）時，上一座新艙的紀錄也會依同樣規則被接管；被接管的紀錄形成鏈，只增不刪。

### 4.7 已解除封存列的開服提醒（[Ctl-1]、[D-13]）

- 已解除的永久封存列照 M7 v1.6 D 留在熱 journal，不歸檔、不刪除，也不碰 T4 檔（[Ctl-1]）。
- 開服時的提醒（舊列 `CollapseService.remindAtStartup`，`:892-899`；HOME 與一般門列 `HomePassage.remindAtStartup`，`:1732-1737`）：該列的 chamber 已拆除（registry 健康而 DEAD）時，改記一則 **INFO**「開服時的提醒：session 仍是 SEALED(<原因>)；原艙已拆除，這筆永久封存紀錄只是保留的紀錄，不需要再處理（在原地同位置、同朝向重建的新艙會接管舊外殼）；每個 server instance 提醒一次」。原艙仍登記（或 registry 讀不到）時，照舊記 ERROR。
- 等級定為 INFO 是 controller 的決定（[Ctl-fix1-3]）：原艙已拆除之後不需要管理員處置，每次開服記 ERROR 會誤導。
- 進入 SEALED 時的 ERROR 不變（`sealedLog`，`:831-842`）。

### 4.8 解除提示字句（[Ctl-2]、[D-13]、[Q17]）

`CollapseService.PERMANENT_RELEASE_HINT`（`:903-904`）改成：「解除佔地：管理員停用原艙並斷電，原艙不再受保護之後可以拆除 Controller（生存模式用鐵鎬以上的鎬子挖，或創造模式攻擊）；也可以在原地重建，請用同一位置、同一朝向，新艙取得新的身分，之後到舊艙去過的宇宙時會接管那裡的舊外殼；封存紀錄保留在 journal，不歸檔、不刪除」。
- 保留「解除佔地：」與「封存紀錄保留在 journal」兩段（既有測試以它們判斷，`M7SealReleaseGameTests` :342-343、`M7HomeDoorGameTests` :1521）。
- 「請用同一位置、同一朝向」落實 [Q17] 選項說明的「伺服器的解除提示寫明「要原地重建，請用同一位置、同一朝向」」；「接管」一詞以 V16 的子字串斷言守住（規格席 M-15）。
- 「生存模式用鐵鎬以上的鎬子挖」落實 [Q23] 的生存可挖（6.1.7）。

## 5. 外觀第一版

[Q5] 選項說明原文：「門板 25 格拼成紫色十字發光大圖（回家門仍看得出不同）、控制器發光青色、旁邊狀態燈依艙的狀態變色（含 Dead Chamber 的外觀）。基岩外殼與尺寸不變，舊艙自動換新外觀。」其中「基岩外殼」的部分由 [Q22]、[Q23] 取代（外殼改成合金，6.1）；尺寸不變照舊。

### 5.1 範圍

- 改：艙門 bulkhead 的拼圖模型與光照、Controller 的模型、燈號與光照；外殼改成合金（材質、模型、轉換見 6.1）；外殼依位置的裝飾、能量柱、走廊的合金見文末修訂 R-3～R-8。
- 不改：7×7×7 的大小與形狀、門板與 Controller 的位置（local (1..5,1..5,0) 與 (3,6,0)，`chamber/ChamberGeometry.java`）、門板與 Controller 的方塊 ID、碰撞與外框、量子膜模型、block entity NBT。結構判定只看方塊種類與開關（`chamber/WorldChamberBlockView.java:17-25`、`chamber/ChamberDetector.java:7-33`）；外殼格接受基岩與合金（6.1.3），本節的新屬性不改變判定。
- 走廊門（側門、回家門）與走廊入口艙維持單格面板、不發光（[Q13]）；走廊頁的外殼是一般合金、入口艙的外殼帶裝飾，門維持單格面板（文末修訂 R-7）。回家門仍用既有的青色單格面板（`models/block/quantum_bulkhead_home.json`），所以看得出不同（第 16 節 B.3）。

### 5.2 門板拼圖（[D-14]、[D-15]）

**屬性**：`QuantumBulkheadBlock` 新增 `PANEL`＝`IntProperty.of("panel", 0, 25)`，預設 0。0＝未拼好；1～25＝位置。bulkhead 的方塊狀態數 2（open）×5（membrane）×2（home_marker）×26（panel）＝**520**（原 20，`MembraneStateTest.java:467`）。`withOpen`／`withDoor` 不改 `panel`（`QuantumBulkheadBlock.java:70-86`，只改 open 與 membrane）。

**位置公式**（[D-14]）：門格在 local (x, y, 0)，x、y 為 1～5（`ChamberGeometry` 的門板）。
- row＝5−y（最上一排是 0）。
- col：門平面軸（`MembraneState.axisFor(outwardFacing)`，`chamber/MembraneState.java:64-68`）上世界座標由小到大排成 0～4，**不依 local x**。
- `panel`＝1＋row×5＋col。
- 模型：位置 (row, col) 的模型，南面與西面貼 tile(row, col)，北面與東面貼 tile(row, 4−col)，上下面是 `#base`（合金材質，6.1.2）。門平面軸是 X 時只看得到南北兩面，是 Z 時只看得到東西兩面（相鄰的門格與外殼都是完整方塊，會互相剔除；推論）。這樣不論從艙外或艙內看，每一格都不鏡像、整面左右順序都正確，不需要朝向屬性（原版推論：方塊面的材質對面向它的觀看者不鏡像；技術席以 1.21 預設 UV 驗算過；以材質截圖確認，5.6）。

**誰在什麼時機寫**（[D-15]）：
1. **玩家開關整面門**：`WorldChamberDoorAdapter.toggleDeferred`（`chamber/WorldChamberDoorAdapter.java:36-52`）門切換成功之後，在同一個延後刷新的範圍內補一趟拼板：只改 `panel`、只寫與目標不同的格。只在原版維度與動態宇宙世界（不含走廊世界 `SuperpositionWorld.KEY`，`superposition/SuperpositionWorld.java:9`）、結構有效的艙（含未登記）（技術席 M-4：走廊入口艙在連接未開時是完整的 7×7×7，玩家點它的門也會走到這裡，`QuantumBulkheadBlock.java:160-167`、`corridor/SessionEntranceAllocator.java:21-33`）。門切換的 mutator 字面不改（`MembraneStateTest` 的守門，`:611-614`）。
2. **供電協調**（`ChamberPowerCoordinator.refreshNow`，`:47-136`）：(a) 原艙分支：這座艙在 registry 有紀錄（含本次剛登記）、艙體 bounds 已載入、結構有效時；(b) 投影分支：Controller 已核實，或是 Dead Chamber（結構有效），而且艙體 bounds 已載入時。門格的 `panel` 不等於公式時補寫。這涵蓋「接上電」與「舊艙、投影艙自動補上」（[Q13]）。和外殼轉換（6.1.5、6.1.6）在同一類時機。
3. **投影寫入**：`ProjectionWriter.targets`（`collapse/ProjectionWriter.java:162-184`）的門目標帶公式的 `panel`（open=true、membrane=none、home_marker=false）。第一次寫入與修復都依它。M8 以前的投影（`panel`＝0）在下一次修復時寫 25 格（加上外殼的 192 格，6.1.6）並因此多做一次 checkpoint；協調器的投影分支（第 2(b) 點）若先補好，修復寫 0 格、不多做（推論；每座至多一次，v1.1 技術席 T-M3）。
- 不寫：走廊幾何（`corridor/CorridorGeometry.java:164-168`）、走廊入口（`corridor/SessionEntranceAllocator.java:21-33`）、走廊世界裡任何艙、玩家放置（預設 0）、未登記也沒開關過門的艙。
- 寫入方式：一律在 `ChamberProtectionService.authorizedMutation` 內（已登記原艙與 COMPLETE 投影的門格受保護，`chamber/ChamberProtectionService.java:52-66`、`:105-118`）；旗標用 `ProjectionWriter.FLAGS`（`NOTIFY_LISTENERS | FORCE_STATE | SKIP_DROPS`，`ProjectionWriter.java:49`；chamber package 不 import collapse，在 chamber 端放同值常數）：不通知鄰格、不做形狀更新。`panel` 不影響形狀、碰撞、opacity 與流體（`QuantumBulkheadBlock.java:100-145` 都不看它）。
- 新增 `QuantumBulkheadBlock.withPanel(state, panel)` 作為唯一寫 `PANEL` 的方法；守門測試擴及 `PANEL`（V18）。
- 拼板寫入的是原艙 A 的門格方塊狀態：第 15 節把「A 的方塊不變」的既有條款排除外觀維護寫入（技術席 I-2，[Ctl-fix1-5]、[Ctl-fix1-16]）。

**比對**：既有以 open＋membrane 判斷門的地方（`ChamberDoorService` 的 `DoorState`、`OriginDoors`、`ChamberPowerCoordinator.doorHasMembrane`、T4 testmod 的 `doorSummary`）不看 `panel`，不改（讀碼）。`ProjectionWriter` 的門格比對含 `panel`（[D-18]）。

### 5.3 Controller 燈號（[D-16]、[D-17]）

**屬性**：`ChamberControllerBlock` 新增 `LAMP`＝`IntProperty.of("lamp", 0, 5)`，預設 0。Controller 方塊狀態數 4（facing）×6＝**24**。

燈號表與 1.5.1 相同（1.5.1 為準）：

| lamp | 燈號 | 條件（`next`＝這次協調要寫的 `ChamberState`） | 比較器（不變） |
| --- | --- | --- | --- |
| 0 | 熄滅 | `next`＝INVALID，而且不是 Dead Chamber（沒電、停用、結構不完整、未核實、未登記、走廊入口） | 0 |
| 1 | 待機 | IDLE | 3 |
| 2 | 就緒 | READY | 7 |
| 3 | 旅程中 | ARMED（含 COLLAPSE、BUSY、SEALED、返還） | 11 |
| 4 | 通道開 | PASSAGE | 15 |
| 5 | Dead Chamber | `next`＝INVALID，而且這座 Controller 是 PROJECTION，`deadChamber` 為真 | 0 |

- 「和比較器一一對應，只多分出 Dead Chamber」（[Q14] 選項說明原文）。
- Dead 的判定：`ChamberSessionGateway` 新增 `deadChamber(world, controller)`（預設 false），`SuperpositionSessionManager` 委派 `HomeEndpointAuthority.deadChamber`（`:33-35`，只讀 registry，不載入 A）。只在投影分支、`next`＝INVALID 時查；同一次刷新的核實與 Dead 判定共用一次端點核對（plan 決定做法）。
- 寫在哪裡（[D-17]，技術席 M-2）：只在這次 `refreshNow` 呼叫過 `changeState` 的分支寫：投影分支（`:70`）、非原艙或非原版維度（`:74`）、身分不符（`:85`）、未登記不能登記（`:92`、`:97`）、原艙協調之後（`:127`；在 `completeReconciliation` 與量子膜正規化之後，`:128-135`）。開頭提早 return 的分支（`:48`、`:51-52`、`:54`、`:55`）沒有算出 `next`、Controller 可能不一致，不寫。目前方塊的 `lamp` 與算出的值不同才寫一次；與 `ChamberState` 有沒有改變無關。`changeState`（`:415-420`）不改。
- 寫入方式：`ChamberProtectionService.authorizedMutation(world, pos, …)`；旗標同 `ProjectionWriter.FLAGS`。同方塊換狀態時 block entity 保留、cachedState 更新（原版推論：`WorldChunk.setBlockState` 同方塊時 `setCachedState`；以 V20 確認）；`onBlockAdded` 再排一次刷新（`ChamberControllerBlock.java:114-118`，已排程時原版去重）。`ChamberLifecycleService.mutateController` 把「換成另一個 Controller 狀態」視為非移除（`chamber/ChamberLifecycleService.java:46-49`），不影響拆除判定。
- 不通知鄰格、不做形狀更新，所以貼著 Controller 的觀察者（observer）不會因燈號改變而觸發、相鄰紅石線不重算（原版推論：`FORCE_STATE` 略過形狀更新、沒有 `NOTIFY_NEIGHBORS`；V20 以 observer 驗）。比較器仍讀 block entity 的 `ChamberState`（`ChamberControllerBlock.java:146-150`），由既有 `updateComparators` 更新（`ChamberPowerCoordinator.java:419`）。
- 既有的 M1 原生輝光粒子（`chamber/ChamberGlowEmitter.java`）不變。
- 寫在 `changeState` 之後的理由：`refreshNow` 開頭讀下的 `block`，在 `:128-131` 以 `chunk.getBlockState(...).equals(block)` 與 `controller.getCachedState().equals(block)` 核對之後才 `completeReconciliation`；燈號若在核對之前寫，核對會失敗、保護協調不完成（讀碼）。
- 燈號寫入的是原艙 A 的 Controller 方塊狀態：第 15 節把「A 的方塊不變」的既有條款排除外觀維護寫入（技術席 I-2，[Ctl-fix1-5]、[Ctl-fix1-16]）。

### 5.4 光照（[D-19]）

- 以方塊設定的 luminance 依狀態給值（`registry/ModBlocks.java:14-19`；三種方塊的其他設定見 6.1.2，不再用 `Settings.copy(Blocks.BEDROCK)`）。初值：

  | 方塊 | 狀態 | 光照 |
  | --- | --- | --- |
  | Controller | lamp 0／1／2／3／4／5 | 0／6／9／12／15／3 |
  | bulkhead | `open=false`、`home_marker=false`、`panel` 在十字上（row＝2 或 col＝2，共 9 格） | 7 |
  | bulkhead | 其他（含開門、量子膜、未拼好、回家門、走廊門） | 0 |
  | 合金 | 依 `deco`（文末修訂 R-4 的表） | 0 或 7（[D-47]） |

- 「控制器依燈號發光（熄滅時不發光）；門板的十字用明亮材質，關著且已拼好的門給中等亮度，截圖後你可以再調。」（[Q14] 題目原文）；[Q7] 選項說明原文「用亮色材質，再讓門板中心與控制器發出光照（照亮周圍）」。光照值在材質截圖確認時可依使用者意見調整（5.6），不改屬性或對應結構。
- 不做 Fabric 渲染 API 的自發光（[Q7]）。
- production 與測試沒有讀光照的判定（技術席全庫 grep `getLightLevel`／`LightType`／`getLuminance` 無結果；`QuantumBulkheadBlock.java:127` 的 `getMaxLightLevel` 是 opacity）。行為變化見第 14 節（艙附近不生成敵對生物、光照 ≥12 會融化附近的雪與冰，原版推論）。

### 5.5 資源清單（[D-20]）

blockstate（`src/main/resources/assets/quantumchamber/blockstates/`）：
- `quantum_bulkhead.json`：`home_marker=false,open=false,panel=0` → 既有 `quantum_bulkhead`（通用面板，不改）；`home_marker=false,open=false,panel=n`（n＝1～25）→ `quantum_bulkhead_cross_n`；`home_marker=true,open=false` → 既有 `quantum_bulkhead_home`；`membrane=none,open=true` → `minecraft:block/air`；四種量子膜照舊（含 `y` 旋轉）。每個狀態恰好對到一個 variant。
- `chamber_controller.json`：`facing=*,lamp=k` 共 24 個 variant，k 對到 `chamber_controller_<燈號名>`，`y` 旋轉沿既有（north 0、east 90、south 180、west 270）。
- `adaptive_alloy.json`（新）：`deco=0` → 一個 variant 陣列，以原版的隨機 variant 在 `adaptive_alloy_1`～`_N`（N＝2～4，截圖確認時定）之間錯開；`deco=1～9` → 文末修訂 R-4 的模型、依 `facing` 旋轉（`floor_cross` 另有 R-4 預先允許的替代對應）。每個狀態恰好對到一個 variant（或一個隨機 variant 陣列）。

模型（`models/block/`）：
- `quantum_bulkhead_cross_template.json`（新）：完整方塊，南、西面 `#a`，北、東面 `#b`，上下 `#base`（合金材質），全部帶 cullface。
- `quantum_bulkhead_cross_1.json`～`_25.json`（新）：parent 為上面的 template，`a`＝tile(row, col)、`b`＝tile(row, 4−col)。
- `chamber_controller_template.json`（新）：底材是合金材質、青色正面；燈條以 `#lamp` 畫在正面左右（[Q14] 題目「例如左右兩條燈」）。底面（開門時從門口仰看得到的那一面，貼著門板最上排的中間格）可另畫 `#lamp`，截圖確認時決定要不要（技術席 M-3：往艙內的那一面貼著天花板外殼格，被剔除、看不到，不畫）。
- `chamber_controller.json`（既有路徑，改內容為 lamp 0「熄滅」，item 模型照舊引用它；它目前的 `base`、`particle` 引用 `minecraft:block/bedrock`，改成合金材質）、`chamber_controller_idle.json`、`_ready.json`、`_active.json`、`_passage.json`、`_dead.json`（新）。
- `adaptive_alloy_1.json`～`_N.json`（新，`minecraft:block/cube_all`）；`adaptive_alloy_strip.json` 與其他 8 個裝飾模型、3 個模板見文末修訂 R-4（只有上色面畫裝飾，[D-46]）；item 模型 `models/item/adaptive_alloy.json`（新，引用一般合金）。
- 不改：`quantum_bulkhead.json`、`quantum_bulkhead_home.json`、`quantum_bulkhead_membrane.json`、門板與 Controller 的 item 模型。

材質（`textures/block/`，16×16 PNG，Claude 依 `docs/mc量子盒構造1～4.png` 繪製，[Q6]）：
- `quantum_door_cross_00.png`～`_24.png`：tile(row, col) 的檔名序號為 row×5＋col。
- `chamber_controller_face.png`（青色正面）、`chamber_lamp_off.png`、`chamber_lamp_idle.png`、`chamber_lamp_ready.png`、`chamber_lamp_active.png`、`chamber_lamp_passage.png`、`chamber_lamp_dead.png`。
- `adaptive_alloy_1.png`～`_N.png`：深灰、黑底，延續概念圖的雜點質感，加上「科幻一點」的面板接縫、倒角邊與少量青色燈點（研究稿二第 10 節；[Q23]「造型也有指示要改」）；一般合金不發光，亮的部分只靠材質本身的亮色。原艙與投影艙共用這一組材質（[Q29] 所選「和原艙同一種，合金本身畫得科幻（建議）」）。
- `adaptive_alloy_strip.png`：概念圖控制器左右的紫色燈條（[Q28]），明亮材質；方塊本身發光（[D-41]）。其他 8 張裝飾材質見文末修訂 R-4。
- 既有 `quantum_membrane.png` 不改。
- 不做投影專用的合金變體（[Q29]）。截圖確認時使用者若改要另一種樣子，依 [R⑦] 改 spec 先問（[Q29] 選項說明「截圖確認時你要另一種樣子，可以再改」）。

檔名、state→模型的對應與上列模型的 texture 變數名由本文固定；圖素、模型的幾何細節（含 Controller 底面要不要畫燈、合金變化圖的張數 N）與光照值在 5.6 的門檻內可調。要增刪其他檔案或改對應，依 [R⑦] 改 spec 先問（文末修訂 R-4 預先允許的 `floor_cross` 替代對應除外）。

client 的 render layer 不改（bulkhead 仍在 cutoutMipped，`src/client/java/dev/quantumchamber/client/QuantumSuperpositionClient.java:18`；合金是不透明完整方塊，用預設 layer）。

### 5.6 材質截圖確認（[Q6]）

[Q6] 選項說明原文：「我用概念圖的配色與構圖畫像素材質，在測試世界截圖給你看，你說哪裡要改再改。風格以概念圖為準，但沒辦法完全一樣。」

- 截圖集合（開發 client、測試世界）：原艙正面門關且已拼好（白天、夜晚各一）；艙內看門；6 種燈號各一（可用 testmod 造出狀態）；未拼好的通用面板；走廊的側門與回家門；sealed 與 passable 量子膜；合金外殼的原艙（近看、遠看）與投影艙；控制器兩側的燈條（白天、夜晚）；合金、艙門、控制器的物品圖示；文末修訂 R-10 的追加項目（艙內裝飾、正面門框、側牆外側、開門的門框、能量柱與它的連續性、投影艙的裝飾、走廊）。
- 證據放在 repo 外（比照既有 `C:\Users\Ben\Documents\QC-acceptance-evidence\<日期>-<主題>\`），附 SHA-256 索引。
- 使用者確認通過之前，材質是暫定；最終 code pin 必須包含確認過的材質。確認的原話與證據索引寫進 M9 note。合金的名稱（「自適應合金」）也在這一道門檻確認，改名只改 lang。
- 使用者要求的改動只限圖素、模型幾何細節、光照值與名稱時，照改、再截圖；改到 5.5 與文末修訂 R-4 固定的部分或屬性結構（含改成投影專用的合金變體、增減裝飾種類、改上色面的類別、改能量柱的頻率）時，依 [R⑦] 先問；同一種裝飾、同一類面之內移動或增減格位，見文末修訂 R-4 最後一段。

### 5.7 與既有判定的關係

- 結構、保護、投影不變格只看方塊種類與 open（5.1），不受 `panel`、`lamp` 與合金的 `deco`、`facing` 影響（讀碼）。外殼格的方塊種類從「只有基岩」放寬為「基岩或合金（任何狀態）」（6.1.3）。
- 供電協調與其他核對 Controller 的地方：`refreshNow` 開頭 `controller.getCachedState().equals(block)`（`:54`）、`SuperpositionSessionManager` 的 `block.equals(controller.getCachedState())`（`:841`、`:1561`、`:1584`）、`HomeEndpointAuthority.actualController`（`:157`）、`ChamberGlowEmitter`（`:35`）、`ChamberLifecycleService`（`:58`）都是「當下方塊」對「當下 cachedState」，燈號寫入兩者同時更新，結論不變（推論）。只有 `refreshNow` 的事後核對（`:128-131`）拿的是開頭讀下的 `block`，所以燈號寫在它之後（5.3）。
- M5 spec 說投影 Controller 是 inert、比較器 0（`S5:577`）：燈號改變是外觀，不是啟動；比較器仍照 M7／M8 的對照表。

## 6. 外殼合金、生存取得與權限

### 6.1 外殼合金與生存取得

**使用者裁示**（原文見 0 節）：
- [Q21]：「好，把第 1 項（生存配方）也放進 M9，感覺沒有嚴謹定義細節遊玩會有很多隱式狀態機」（第 1 項指 controller 回覆中的「生存模式拿不到艙的方塊」，M9 note 第 21 題）。
- [Q22]：「原艙外殼可以比造你之前建立的原創方塊，你可以理解盒子外層是一種主動適應的合金，用來抵消外界對內部的任何接觸影響來達到量子疊加」。
- [Q23]（原文分五行，前四行）：「對，照這個讀法繼續」「已經用基岩蓋好的舊艙要轉換成合金而且造型也有指示要改」「投影艙（穿越後在對面宇宙出現的那座）的外殼，也改成合金造型你可以科幻一點」「生存模式下什麼時候挖得動。只有沒通電、沒在使用中的原艙才挖得動，挖了會掉回方塊；投影艙一律挖不動。」
- [Q25]「中等：鐵、黑曜石、紫水晶（建議）」、[Q26]「不擋合成，拿到材料時顯示（建議）」、[Q27]「接受，寫進已知限制（建議）」、[Q28]「只做控制器兩側燈條（建議）」、[Q29]「和原艙同一種，合金本身畫得科幻（建議）」（題目與選項說明原文見 0 節）。

**controller 整理的已定四點**（[Q22]、[Q23]）：(1) 原艙外殼改成新的合金方塊；(2) 已用基岩蓋好的舊原艙要轉換成合金，外觀照概念圖改；(3) 投影艙的外殼也改成合金；(4) 生存模式下只有沒通電、沒在使用中的原艙挖得動、挖了掉回方塊，投影艙一律挖不動。

**做法**：controller 依研究稿二 15.1、15.2 採用（[Ctl-fix1-11]～[Ctl-fix1-19]，第 16 節 A.15～A.23），加上 [Q28]、[Q29] 與 controller 對 fix1 報告的處置（[Ctl-fix1-20]～[Ctl-fix1-25]，A.24～A.29）；本節落實，起草者的補充以 [D-n] 標出。

#### 6.1.1 現況（讀碼）

- 一座原艙：7×7×7＝343 格；interior 5×5×5＝125 格（不檢查材料）；邊界 218 格＝外殼 192 格＋門板 25 格＋Controller 1 個（`chamber/ChamberGeometry.java:11-13`、`:39-54`；研究稿二 2.1 的精算）。
- 結構判定的外殼格只接受原版基岩（`chamber/WorldChamberBlockView.java:19`、`chamber/ChamberDetector.java:25`）；同一個判定用在原艙登記（`ChamberPowerCoordinator.java:91`）、投影與原艙的核對（`HomeEndpointAuthority.java:92`、`:116`）、T4 檔 `HomeClosure.entrySignal`（`collapse/HomeClosure.java:304-310`）、門的切換（`ChamberControllerBlock.java:78`、`ChamberLocator`）。
- 寫外殼的地方都寫基岩：投影寫入（`collapse/ProjectionWriter.java:165`、`:178`）、走廊幾何（`corridor/CorridorGeometry.java:163`）、走廊入口艙（`corridor/SessionEntranceAllocator.java:32`）。
- 門板與 Controller 是 `Settings.copy(Blocks.BEDROCK)`（`registry/ModBlocks.java:14-19`）；javap（研究稿二 2.3）：基岩是 `strength(-1.0f, 3600000.0f).dropsNothing().allowsSpawning(never)`，`Settings.copy` 複製掉落表，所以兩者生存挖不動、沒有掉落。
- 沒有任何合成配方：`src/main/resources/data/quantumchamber/` 只有 `dimension/` 與 `dimension_type/`；兩種方塊只在創造模式物品欄的紅石分頁（`registry/ModItems.java:18-23`）。藥水有釀造配方（`registry/ModPotions.java:27-32`，粗製藥水＋回響碎片）。
- 保護：已登記、power state 不是 OFF（或 OFF 但本 instance 還沒核對）的原艙整個 7×7×7，與 COMPLETE 投影的不變量 cell，拒絕未授權的寫入（`chamber/ChamberProtectionService.java:52-66`、`:105-118`；`reconciledOffOrigins` 不持久化，`:30-31`，協調開頭撤銷、結尾發布，`:84-103`；同艙另一端開始旅程時撤銷，`:89-91`）。registry 還沒附掛時 `mayMutate` 回 true（`:110`）。
- 拆除：只限創造模式、已 OFF、保護已解除，經 `ChamberLifecycleService.dismantleOrigin`（`chamber/ChamberLifecycleService.java:29-38`：先查 OFF 與 `permitsRemoval`，再移除）（`chamber/ChamberMaintenanceInteraction.java:40-74`）。未登記的 Controller 回 PASS（`:56-60`），交給原版（生存仍挖不動）。

#### 6.1.2 三種方塊的屬性（[Ctl-fix1-11]，研究稿二 4.1～4.3）

| 項目 | 合金 `quantumchamber:adaptive_alloy`（新） | 艙門 `quantumchamber:quantum_bulkhead` | 控制器 `quantumchamber:chamber_controller` |
| --- | --- | --- | --- |
| 名稱（lang key `block.quantumchamber.<id>`） | zh_tw「自適應合金」、en_us「Adaptive Alloy」（新；截圖確認時可改名） | 「量子艙門」（不變） | 「腔室控制器」（不變） |
| 方塊狀態屬性 | `deco`（原版 `IntProperty` 0～9，預設 0）與 `facing`（`HORIZONTAL_FACING`，預設 north）：依位置的裝飾（文末修訂 R-2、R-3，[D-45]） | open、membrane、home_marker、panel（5.2） | facing、lamp（5.3） |
| 形狀與光 | 完整不透光方塊；luminance：依 `deco`（文末修訂 R-4，[D-47]） | 不變；luminance 見 5.4 | 不變；luminance 見 5.4 |
| 硬度 | 25（初值；試玩與截圖確認時可調；研究稿二估：鑽石鎬約 4.7 秒、鐵鎬約 6.3 秒） | 同合金 | 同合金 |
| 爆炸抗性 | 3,600,000（同基岩） | 同 | 同 |
| 工具 | `requiresTool()`，加入 `minecraft:mineable/pickaxe` 與 `minecraft:needs_iron_tool` | 同 | 同 |
| 活塞 | `PistonBehavior.BLOCK` | 同（現況） | 同（現況） |
| 生怪 | `allowsSpawning(never)` | 同（現況由 copy 帶來，改寫後要明確設定） | 同 |
| 免疫 | 加入 `minecraft:wither_immune`、`minecraft:dragon_immune` | 同 | 同 |
| 掉落 | 掉自己（`data/quantumchamber/loot_table/blocks/adaptive_alloy.json`，條件 `survives_explosion`）；裝飾格也掉一般合金（物品放下是 `deco=0`、`facing=north`） | 掉自己（物品；放下是預設狀態：關門、`panel=0`） | 掉自己，**不帶** block entity 的資料（chamber UUID 不跟著走；重新放置就是新艙、新 UUID） |
| 放置 | 只在原版維度，所有遊戲模式都一樣（6.1.7） | 同 | 同 |
| 創造物品欄 | 紅石分頁，與另兩種放在一起（controller 採用，[Ctl-fix1-24]） | 紅石分頁（現況） | 紅石分頁（現況） |

- `Settings` 不再用 `Settings.copy(Blocks.BEDROCK)`（會複製空掉落表，javap，研究稿二 2.3）；改用 `copyShallow` 或 `create()`，明確設定上表各項。bulkhead 自己覆寫的 `suffocates`／`blockVision`（`chamber/QuantumBulkheadBlock.java:54-57`）不受影響。
- 新方塊在 `ModBlocks` 的 class init 內註冊，`ModBlocks` 不得引用 `ModItems`（M6 canonicalizer JUnit 在 registry freeze 前只初始化 `ModBlocks`，`src/test/java/dev/quantumchamber/universe/Minecraft121SettingsCanonicalizerTest.java:188-190`、`:1568`；研究稿二 2.5）。
- 聲音用金屬類（例如 `BlockSoundGroup.NETHERITE`；controller 採用，[Ctl-fix1-24]，具體的 sound group 由 plan 定）。
- `deco` 用原版 `IntProperty`、`facing` 用原版 `DirectionProperty`（v1.4；v1.3 是 `strip` 的 `BooleanProperty`）：`propertyDomain` 接受這些原生類別（`universe/Minecraft121RegistryLeafContracts.java:208-217`），與 [D-16] 的原則一致；M6 canonicalizer JUnit 的 fixture 前提只關於 Controller（`Minecraft121SettingsCanonicalizerTest.java:1474-1486`），合金不在其中（推論）。
- 加了掉落就必須同時有上表的 `wither_immune`、抗性 3,600,000 與 6.1.7 的閘門，否則有複製物品的漏洞（6.1.8）。

#### 6.1.3 結構判定（[Ctl-fix1-12]，研究稿二第 8 節）

- `WorldChamberBlockView.cellAt`（`chamber/WorldChamberBlockView.java:17-25`）把合金（任何 `deco`、`facing`）也對到 `ChamberCell.BEDROCK`；裝飾格放的是一般合金或基岩也照樣有效（裝飾不是判定條件）；enum 名不改，Javadoc 改成「外殼格」（研究稿二 4.1：`ChamberDetectorTest`、`ChamberLocatorTest` 不必動）。
- **永久逐格接受基岩與合金，可以混**，不設期限。理由（研究稿二第 8 節）：轉換逐格寫、沒有 journal，當機留下的混合外殼必須有效；轉不到的艙永遠存在（沒載入的原艙、永久封存的艙、沒再造訪的投影），只接受合金會讓它們一載入就無效，困在舊投影裡的人回不了家；T4 testmod `M7HomeClosurePhases.java:717-726` 用基岩建 A，只接受合金就得改 T4 檔。
- 這只是相容：生存拿不到基岩，所有能活動的艙都會轉成合金（6.1.5、6.1.6），不改變「舊艙要轉成合金」的結果（controller 的決定）。
- 依賴這個判定的 T4 檔 `HomeClosure.entrySignal`（`collapse/HomeClosure.java:304-310`）不改，它的判定隨 `WorldChamberBlockView` 變寬（「合金也有效」）；第 15 節寫明（[Ctl-fix1-16]）。

#### 6.1.4 合成、配方與配方書（[Q25]、[Q26]、[Ctl-fix1-17]）

工作台 3×3 有序合成（研究稿二 11.2 方案 B；controller 確認研究稿的「紅石磚」是紅石方塊 `minecraft:redstone_block`）：

| 物品 | 配方（圖形） | 產出 | 配方檔 `data/quantumchamber/recipe/<id>.json` | category |
| --- | --- | --- | --- | --- |
| 自適應合金 | `IOI`／`OAO`／`IOI`：I＝鐵錠、O＝黑曜石、A＝紫水晶碎片 | 8 | `adaptive_alloy.json` | building |
| 量子艙門 | `ASA`／`SES`／`ASA`：A＝自適應合金、S＝紫水晶碎片、E＝終界珍珠 | 5 | `quantum_bulkhead.json` | redstone |
| 腔室控制器 | `AYA`／`ECE`／`ARA`：A＝自適應合金、Y＝終界之眼、E＝回響碎片、C＝紅石比較器、R＝紅石方塊 | 1 | `chamber_controller.json` | redstone |

- 一座艙的用量（計算）：合金 192（外殼）＋20（5 次艙門）＋4（控制器）＝216＝27 次合成；合計 108 鐵錠、108 黑曜石、47 紫水晶碎片（合金 27＋艙門 20）、6 終界珍珠（艙門 5＋終界之眼 1）、1 烈焰粉（終界之眼）、2 回響碎片、1 紅石比較器、1 紅石方塊。與 [Q25] 選項說明「一座艙約 108 鐵錠、108 黑曜石、47 紫水晶碎片、6 終界珍珠、2 回響碎片」一致。
- 檔案格式（1.21 data pack；原版推論，目錄名單數已由 testmod 實證，研究稿二第 12 節）：`{"type":"minecraft:crafting_shaped","category":…,"pattern":[…],"key":{…},"result":{"id":…,"count":…}}`；1.20.5 起 `result` 是 `{"id","count"}`。
- 合成不設門檻（[Q26]）：配方任何時候都能用。
- 配方書：隱藏的 recipe 進度（不出現在進度畫面），檔案 `data/quantumchamber/advancement/recipes/building/adaptive_alloy.json`、`…/recipes/redstone/quantum_bulkhead.json`、`…/recipes/redstone/chamber_controller.json`：
  - 合金：第一次拿到紫水晶碎片（`minecraft:inventory_changed`，`minecraft:amethyst_shard`）時解鎖；
  - 艙門與控制器：第一次拿到自適應合金時解鎖；
  - 格式比照原版（`parent: minecraft:recipes/root`、`has_material` 或 `has_the_recipe`、`rewards.recipes`；原版推論，研究稿二第 12 節）。
- 掉落表 3 個（`data/quantumchamber/loot_table/blocks/<id>.json`；路徑對應原版預設的 `quantumchamber:blocks/<id>`，javap：`AbstractBlock.getLootTableKey` 在 `lootTableKey` 為 null 時如此推導，研究稿二第 12 節）。
- tags 4 個（`"replace": false`）：`data/minecraft/tags/block/mineable/pickaxe.json`、`needs_iron_tool.json`、`wither_immune.json`、`dragon_immune.json`，`values` 列三個方塊 id。
- 這些資源不影響 M6 的設定快照指紋、testmod 的 refresh seal 觀測、release JAR 檢查與 main-only（研究稿二 2.5 的盤點）。

#### 6.1.5 舊原艙的外殼轉換（[Ctl-fix1-13]，研究稿二第 5 節）

- **寫入者**：`ChamberPowerCoordinator.refreshNow` 的原艙分支（每 20 ticks 的排程刷新、chunk 載入時的 load-sync、紅石鄰格更新都會觸發，`ChamberControllerBlock.java:130-138`、`:156-158`）。
- **位置**：身分核對與新登記（`ChamberPowerCoordinator.java:80-103`）之後、`reconcile`（`:107`）之前：新登記或閒置的艙在出發之前就轉好；新登記的艙在登記的同一次刷新轉換，所以旅程一律從合金艙出發（研究稿二 5.1）。
- **條件（全部成立才寫）**：(1) 原艙分支、registry 有這座艙的紀錄（含本次剛登記）而且沒有 destroyed；(2) `boundsLoaded`（`:405-413`）；(3) 結構判定有效（6.1.3；不完整就不轉，也不補缺格）；(4) 下列其一：
  - (4a) presence＝NONE（同艙任何一端都沒有旅程），而且 power state 是 OFF 或 POWERED；
  - (4b) 與 M7 v1.6 D 的解除**相同的即時條件**：這次刷新讀到的實際電位是 LOW（`refreshNow` 的 `powered` 為假，`ChamberPowerCoordinator.java:56`）、registry 紀錄已停用（`!record.enabled()`），而且 `ChamberSessionGateway.permanentlySealedOnly`（`chamber/ChamberSessionGateway.java:30`；production 是 `SuperpositionSessionManager.permanentlySealedOnly`，`superposition/SuperpositionSessionManager.java:340-349`，純函式 `:359-372`）為真；也就是 `releasesPermanentSeal`（`ChamberPowerCoordinator.java:373-374`）的三個條件（[Ctl-fix1-20]；v1.2 技術席 T2-M1）。**不讀 registry 記的 power state**：它可能是旅程開始之前留下的 OFF（例如 A 斷電、chunk 卸載之後，有人從投影經一般門出發；出發不載入 A，`claimProvisional` 只撤銷記憶體裡的核對結果，`SuperpositionSessionManager.java:141`），這趟永久封存之後 A 載入時，舊的 OFF 會讓還沒解除的 A8 被轉換。用即時條件，(4b) 只在解除成立的那幾次刷新成立：同一次刷新接著跑的 `reconcile` 以同樣的條件解除（`:224`、`:229-230`），所以解除的那一次刷新就轉，不必等下一次。presence 是 COLLAPSE（只剩舊列的封存）或 BUSY（有 HOME 列或一般門列的封存）都成立（v1.1 技術席 T-M2，[Ctl-fix2-2]）。讀碼：`permanentlySealedOnly` 為真時這座艙至少有一列、每一列都是永久封存，舊列的 SEALED 讓 presence 是 COLLAPSE，只有 HOME 列或一般門列時是 BUSY（`SuperpositionSessionManager.java:307-319`），所以實作不必另判 presence。
  
  其他情況（presence 是 BUSY、COLLAPSE 而解除的三個條件有一個不成立，PASSAGE、ARMING、ACTIVE、RETURNING、UNKNOWN，以及還沒解除的永久封存）都不轉。
- **(4b) 不會在旅程進行中成立**（讀碼推論，[Ctl-fix2-2]）：`permanentlySealedOnly` 要求沒有 runtime 或暫占、沒有未確認的寫入、這座艙每一列在 current 與 flushed 都相同、不在 roll-forward 或隔離、沒有走廊 reservation 或進行中的操作，而且每一列都是永久原因的 SEALED（`:359-372`）。任何進行中的旅程（ARMING 到 PASSAGE_READY、COLLAPSING、可重試的 SEALED、選了門之後的返還）都有一列不是永久封存，或有 runtime、暫占、reservation，所以為假。(4b) 用的是與解除相同的即時條件，不讀 registry 的 power state，所以只在解除成立的刷新轉；重新供電或啟用就不成立、離開 A9（1.5.2）。同一座艙同時只有一趟旅程，封存列還在時新旅程也不會開始（M8 第 6 節，`globalChamberBusy` 含任何列，`SuperpositionSessionManager.java:120-131`）。
- **寫什麼**（[D-45]、[D-46]）：192 個外殼格逐格算目標（文末修訂 R-3 的表）。目前是基岩的格，換成目標；目前是合金而狀態不等於目標的格，改成目標；其他格（空氣、別的方塊）、門板、Controller、interior 一律不碰。
- **怎麼寫**：`ChamberProtectionService.authorizedMutation` 內，旗標同 `ProjectionWriter.FLAGS`（chamber 端放同值常數）。不通知鄰格、不做形狀更新；換成同樣是完整不透光的方塊，碰撞、窒息都不變；光照只在 46 個發光的裝飾格改變（文末修訂 R-4）。`mutateController` 只對 Controller 錨點有作用（`ChamberLifecycleService.java:46-49`），外殼格不受影響。
- **log**：每座艙轉換完成記一則 INFO（chamber、格數）；轉換丟出例外時記 WARN，不擋這次協調（結構判定接受基岩，不轉也能用）。
- **當機與部分完成**：不寫 registry、journal、ledger（`ChamberRecord` 的 9 個欄位沒有材料，`chamber/ChamberRecord.java:10-19`），不必升版、不必 checkpoint；當機時外殼可能一半基岩一半合金，仍是完整的艙，下一次協調補完；轉換冪等。
- **各種艙的結果**：

  | 艙的狀況 | 轉不轉 |
  | --- | --- |
  | 未登記的艙（只蓋好、還沒供電） | 不轉；供電登記的同一次刷新轉 |
  | 閒置的已登記原艙（OFF 或 POWERED、presence NONE；含停用、地獄與終界的原艙） | 轉 |
  | 旅程中（含另一端 BUSY、困在投影裡的人有列、PASSAGE） | 旅程結束、presence 回到 NONE 之後才轉；旅程期間 A 的外殼不變 |
  | 永久封存、還沒解除（presence COLLAPSE，power state 不是 OFF） | 不轉，維持原本的外殼（第 14 節） |
  | 永久封存、M7 v1.6 D 解除之後（停用、實際斷電，封存列保留；presence 仍是 COLLAPSE 或 BUSY；舊列、HOME 列、一般門列的封存都一樣） | 轉（條件 (4b)，[Ctl-fix1-20]、[Ctl-fix2-2]）；解除的那一次刷新就轉 |
  | 永久封存、還沒解除，但 registry 留著旅程開始之前的 OFF（A 仍啟用或有電） | 不轉：(4b) 看即時的電位與停用，不看 registry 的 OFF（v1.2 技術席 T2-M1） |
  | 玩家用合金新蓋（全部是一般合金） | 登記的同一次刷新寫好 58 個裝飾格 |
  | 已拆除原艙留下的基岩外殼（沒有 Controller） | 不轉（沒有協調器）；原地重建、登記之後轉 |

#### 6.1.6 舊投影的外殼轉換與走廊（[Ctl-fix1-14]、[Ctl-fix1-15]，研究稿二第 6 節）

- **投影寫入**：`ProjectionWriter.targets`（`collapse/ProjectionWriter.java:162-184`）的外殼目標由基岩改成文末修訂 R-3 的表（`:165`；[D-45]、[D-46]）。第一次寫入直接寫合金；舊投影在下一次被造訪（`ALREADY_COMPLETE` → REPAIR）時，`needsWrite` 判 192 格不同而寫成合金（加上 25 格 `panel`），依 `DestinationPreparer.java:246-299` 在 READY 之前多做一次 checkpoint；旅程預載 U 時 Controller 隨 chunk 載入經 load-sync 刷新（`chamber/ChamberControllerLoadSyncQueue.java` 的 `processDue`），協調器的投影分支（下一點）可能先把外殼（含裝飾）、`panel` 補好，這時修復寫 0 格、不多做 checkpoint。所以每座舊投影**至多**多一次 checkpoint，誰先轉取決於同一個 END tick 裡的先後（推論，v1.1 技術席 T-M3）；兩條路徑的結果相同。接管（第 4 節）走 REPAIR，同樣換成合金。修復時玩家站在地板上，bbox 與外殼格只是相接、不相交，不會等（原版推論：`Box.intersects` 用嚴格不等式，研究稿二 6.1）。
- **協調器的投影分支**（`ChamberPowerCoordinator.java:61-71`）：條件比照 5.2 第 2(b) 點：Controller 已核實或是 Dead Chamber、bounds 已載入、結構有效，而且投影是 COMPLETE（PENDING 交給寫入器）；把外殼寫成文末修訂 R-3 的表（目標與 6.1.5 相同）。涵蓋不會再被造訪的投影（Dead Chamber、有人困在裡面的外殼、很少回去的宇宙）。寫入方式與 6.1.5 相同。
- **兩條路徑同時跑也安全**（讀碼推論，研究稿二 6.2）：兩者都朝「外殼＝合金」寫、都在 server thread；協調器先轉時修復寫 0 格；修復的 checkpoint 之後、驗證之前協調器轉了剩下的格時，驗證寫 0 格、READY，當機後投影回到 checkpoint 時的基岩，仍是有效的投影（6.1.3），之後再轉。保護索引只看幾何，換材料不影響保護。索引退化時 `projectionControllerAt` 可能是 false，協調器不進投影分支、不轉（fail safe）。
- **沒載入的宇宙不強制載入**：舊投影在玩家靠近（chunk 載入 → Controller 刷新）或旅程再次造訪時轉換；從沒再去過的投影一直是基岩，沒有人看得到，也不影響判定（研究稿二 6.3）。
- **Dead Chamber 判定**不受影響：`HomeEndpointAuthority.deadChamber` 不看外殼材料（`:33-35`）；Dead Chamber 的外觀靠燈號 5。
- **投影與原艙同一種合金**（[Q29] 所選說明：「原艙與投影艙都用同一種合金，合金材質照概念圖的深色金屬加科幻細節來畫。最簡單；截圖確認時你要另一種樣子，可以再改。」）：不做投影專用的變體（v1.1 初版曾列為待決，已由 [Q29] 結案）。截圖確認時使用者若改要另一種樣子，要另立一個不可取得的方塊（合金的屬性是位置裝飾 `deco`、`facing`，不分原艙與投影；文末修訂 R-2），會改 5.5、6.1.3、本節、V 列與第 13 節，依 [R⑦] 改 spec 先問。
- **走廊**（v1.4）：走廊頁是一般合金、入口艙帶裝飾（[Q40]，文末修訂 R-7、[D-49]）；M2 的固定測試依文末修訂 R-13 精確替換；入口艙經結構判定，合金照常有效。

#### 6.1.7 生存挖掘與放置（[Ctl-fix1-15]，研究稿二 4.2、4.4、第 7 節）

**「沒通電、沒在使用中」的定義**（全部成立才挖得動、掉回方塊）：
1. 挖的人不是創造模式（創造模式照舊，只受保護限制，不掉落）。
2. 方塊是合金、艙門或控制器之一（基岩維持原版，挖不動）。
3. 所在世界是原版維度（主世界、地獄、終界，`DimensionRole.fromVanillaKey` 有值）。平行宇宙與走廊一律否：**投影艙一律挖不動**，不依賴保護索引是否健康（PENDING 與退化時投影不受索引保護，研究稿二 2.4）。
4. server 已附掛健康的 chamber registry；沒有就挖不動（fail closed；不能直接沿用 `mayMutate` 在 registry 為 null 時回 true 的行為，`ChamberProtectionService.java:110`）。
5. `ChamberProtectionService.mayMutate(world, pos)` 為真：(a) 不在任何已登記原艙的範圍內（未登記的艙、零散方塊、已拆除原艙留下的外殼）；或 (b) 在某座已登記原艙的範圍內，而且該艙 power state 是 OFF、本 instance 已核對過、ORIGIN、沒有 destroyed（`:105-118`）。
6. (b) 的情況另加：該艙 Controller 此刻沒有紅石輸入（`world.isReceivingRedstonePower(record.anchorPos())`，補上「剛接上電、下一次協調之前」的空窗）。**讀之前先以既有的 `ChamberRedstoneService.powerNeighborhoodLoaded(world, record.anchorPos())`（`chamber/ChamberRedstoneService.java:27-34`，只查已載入的 chunk、`getWorldChunk` 不載入；協調器讀電位前也先做同一個檢查，`ChamberPowerCoordinator.java:55-56`）確認 Controller 的供電鄰域已載入；未載入時這一點視為不成立（拒絕），不讀紅石、不同步載入 chunk**（v1.2 技術席 T2-M2）。挖的那一格已載入，不代表 Controller 所在的 chunk 也已載入（艙可以跨 chunk 邊界）；在未載入的 chunk 讀紅石會同步載入它（原版推論）。
7. 挖控制器另要 `ChamberCollapsePort.roots().permitsRemoval(registry, uuid)`（M7 [R3]），並走下面「生存拆除」的路徑。

對照（研究稿二 7.2，讀碼）：未登記可；POWERED、RETURNING、UNKNOWN 不可；OFF 但開服或區塊載入後還沒協調過不可（約 1 秒內就協調）；OFF 但同艙另一端剛開始旅程（暫占）不可；presence 不是 NONE 不可；只剩已確認的永久封存、已停用、實際斷電（M7 v1.6 D 的解除）可；停用、閒置、沒電可。

**閘門**：
1. **維度閘門**：三種方塊覆寫 `calcBlockBreakingDelta`（javap：`AbstractBlock` 的 protected 方法，可覆寫；研究稿二 4.2）：所在世界不是原版維度時回 0。client 與 server 算出同樣結果，平行宇宙與走廊裡連裂痕都不會出現。原版維度裡依硬度與工具照常。
2. **開始挖的閘門（server）**（[D-43]、[D-44]）：`AttackBlockCallback` 的 server 分支。Fabric 原始碼（fix2）：server 在 `ServerPlayerInteractionManager.processBlockBreakingAction` 收到 START_DESTROY_BLOCK 時觸發它（`ServerPlayerInteractionManagerMixin.startBlockBreak`），回非 PASS 時對玩家送該格的方塊更新（與 block entity 的更新封包）並取消這次開始挖。非創造、非旁觀的玩家攻擊這三種方塊時：
   - 非原版維度：回 FAIL，送 `m9.mine_refused_projection`「投影艙與走廊的方塊挖不動。」（新 key，[D-44]，v1.1 技術席 T-M4，[Ctl-fix2-3]）；不送 `m9.mine_refused`（照做也挖不動，那句會說錯）。
   - 原版維度：上面的定義成立（挖控制器另要第 7 點）回 PASS，讓原版的挖掘開始；不成立回 FAIL，並送 `m9.mine_refused`「這座艙還有電、正在使用中，或還在核對狀態；斷電並等旅程結束後才挖得動。」（新 key，[D-40]）。
   - 控制器：取代 `ChamberMaintenanceInteraction.attack`（`:40-74`）在生存模式一律回 `DISMANTLE_REQUIRES_CREATIVE` 的行為；未登記的控制器在原版維度照舊 PASS（定義的 5(a)，與現行 `:56-60` 相同）。創造模式的拆除路徑與它的字句（`maintenance.dismantle_not_returned` 等）不變。`dismantle_requires_creative` 的 key 保留（不再由生存送出）。合金與艙門目前沒有攻擊處理，新增同樣的判斷（放在哪個類別由 plan 定）。
   - **判斷的位置**（v1.2 技術席 T2-M2）：上面三點的新判斷（含合金與艙門）一律放在 `ChamberMaintenanceInteraction.attack` 既有的 `ServerWorld` 檢查（`:48`）與非法封包 guard（`:49-52`：玩家不在同一世界、構不到、超出高度、`canPlayerModifyAt` 不允許、該格 chunk 未載入時回 PASS）之後；若另寫一個 `AttackBlockCallback`，開頭要有相同的 guard。理由：guard 的註解寫明「非 PASS 會觸發 Fabric 座標同步，不能用它拒絕未載入遠端目標」；Fabric 的 `startBlockBreak` 在回非 PASS 時以 `world` 建該格的方塊更新並讀它的 block entity（Fabric 原始碼（fix2）），放在 guard 之前就會對未載入或越界的格讀方塊、觸發同步載入。判斷裡讀 Controller 紅石的部分照定義第 6 點，Controller 的供電鄰域未載入時拒絕、不載入。
3. **挖完的閘門（server）**：`PlayerBlockBreakEvents.BEFORE`（Fabric 原始碼：注入在 `tryBreakBlock` 的 `onBreak` 之前，回 false 時不呼叫 `postMine`，所以不扣耐久、不掉落；研究稿二 4.2）：非創造玩家挖完這三種方塊時依上面的定義再判斷一次（挖的期間狀態可能改變，例如重新供電），不成立就取消並送 `m9.mine_refused`。
4. **client 端與 server 端一致**（[D-43]，v1.1 規格席 S-M7，[Ctl-fix2-5]）：
   - Fabric 原始碼（fix2）：client 端的 `ClientPlayerInteractionManagerMixin` 在 `attackBlock` 第一次呼叫 `GameMode.isCreative()` 的位置觸發 `AttackBlockCallback`；回非 PASS 時取消原版後續、回傳 `result == SUCCESS`，回 SUCCESS 或 CONSUME 時另送一個 START_DESTROY_BLOCK，回 FAIL 時不送封包；`updateBlockBreakingProgress` 只在創造模式觸發這個 callback。javap（fix2）：原版 `attackBlock` 在生存模式設定挖掘狀態（`breakingBlock`、`currentBreakingPos`）是在那個 `isCreative()` 之後；`updateBlockBreakingProgress` 在不是正在挖這一格時改呼叫 `attackBlock`。
   - 推論：client 端對生存玩家回 SUCCESS 時，每個 tick 只重送 START、從不進入挖掘狀態，也從不送 STOP_DESTROY_BLOCK；生存模式的 server 只在 STOP 時（或 START 時一下就挖得掉）才移除方塊（原版推論），所以永遠挖不動。回 FAIL 時連 START 都不送。也就是 client 分支回非 PASS，生存玩家就挖不動，server 怎麼判都沒用。
   - 現況（讀碼）：`ChamberMaintenanceInteraction.attack` 的 client 分支（`:41-46`）對旁觀回 FAIL；Controller 有 chamber UUID 或 `instanceKind` 不是 ORIGIN 時回 SUCCESS，否則 PASS。Controller 的 block entity 沒有同步到 client（`ChamberControllerBlockEntity` 沒有覆寫 `toInitialChunkDataNbt` 或 `toUpdatePacket`，grep），client 端的 chamber UUID 是 null、`instanceKind` 是預設的 ORIGIN（`chamber/ChamberControllerBlockEntity.java:16`），所以目前實際一律 PASS（推論；v1.1 技術席同此結論）。這只是因為沒有同步而碰巧成立。
   - **規定**：client 分支對非創造、非旁觀的玩家攻擊這三種方塊**一律回 PASS**，不看 client 端的 block entity 或方塊狀態（之後若加 block entity 同步也不變）；旁觀照舊 FAIL；創造模式照現行。可不可以挖只由 server 的第 2、3 點判斷；client 唯一自己擋的是第 1 點的維度閘門（兩端以同一個維度 key 算出同樣的 0）。
   - 兩端一致的結果：該挖的，client 照原版開始挖、送 START，server 第 2 點 PASS、照原版累積進度，挖完 client 送 STOP，server 第 3 點再判一次後移除、掉落。不該挖的（原版維度）：server 在開始挖時就拒絕並送 `m9.mine_refused`；client 不知道電位與核對狀態，仍照原版顯示裂痕，挖到底時方塊可能在 client 端短暫消失、再由 server 的方塊更新還原（原版推論，未核；H08 看實際情形，列第 14 節）。非原版維度：兩端的進度都是 0、沒有裂痕，server 送 `m9.mine_refused_projection`。
5. **生存拆除**：控制器在原版挖完的那一刻，於 `BEFORE` 內重用既有、已測過的 `ChamberLifecycleService.dismantleOrigin`（`:29-38`：先查 OFF 與 `permitsRemoval`，再在 `authorizedMutation` 內移除），成功後依 `player.canHarvest` 以 `Block.dropStacks` 掉落控制器，然後回 false 取消原版的第二次移除（比照 `ChamberMaintenanceInteraction.java:72` 的「避免同一輸入再執行第二次 mutation」）。不走「原版 `removeBlock` 加 `mutateController` 事後清 registry」：那條路先改世界、後判 `permitsRemoval`，被拒時會留下沒有 Controller 的 registry 紀錄（推論，研究稿二 4.2）。未登記的控制器照原版挖、掉落。

**挖了之後**（讀碼推論，研究稿二 7.3）：
- 未登記的艙：結構不完整，沒有其他效果。
- 已登記、OFF 的艙挖掉一格外殼或艙門：結構不完整（1.5.2 的 A0r；永久封存已解除的艙仍是 A9）；registry 紀錄保留；重新供電時保護恢復、資格判定 INVALID_STRUCTURE（比較器 0），要先斷電、等 OFF 才補得上；這座艙的投影的回家門檢查得到 `INVALID_STRUCTURE`（`HomeEndpointAuthority.java:116`），依 M7 鎖住並說明原因。拼板補寫要求結構有效（5.2）。
- 挖掉控制器：就是拆除；registry 移除，`onRootEvent(DESTROYED)`（`ChamberRegistry.java:119-129`），這座艙的所有投影變成 Dead Chamber；重建是新身分，到舊宇宙時接管舊外殼（第 4 節）。拆完之後剩下的合金與艙門不在任何已登記範圍內，全部可挖。

**放置**（[Ctl-fix1-15]，研究稿二 4.4）：三種方塊在非原版維度不能放置（`getPlacementState` 回 null，放置失敗、物品不消耗；原版推論），對放置的玩家送 `m9.place_refused`（[D-37]）。**所有遊戲模式都一樣，含創造模式**（[Ctl-fix2-4]，v1.1 規格席 S-M6）：`getPlacementState` 回 null 時創造模式也放不下；這收掉了現在「創造模式可以在宇宙或走廊裡放門板與控制器」的能力（第 14 節）。宇宙裡蓋的艙本來就不會成為原艙（`ChamberPowerCoordinator.java:73-75`），沒有玩法損失；投影寫入與 `/setblock` 等指令走 `setBlockState`、不經 `getPlacementState`，不受影響（原版推論）。plan Step 0 以 grep 盤點 testmod 有沒有以玩家放置物品的方式在非原版維度放這三種方塊（有的話改用 `setBlockState`，語意不變）。

#### 6.1.8 掉落與複製漏洞（研究稿二 4.3）

| 途徑 | 行為 | 對策 |
| --- | --- | --- |
| 玩家挖掘，保護擋下 `setBlockState` | javap：`tryBreakBlock` 只有 `removeBlock` 回 true 時才掉落，但 `postMine`（扣耐久）照做 | `BEFORE` 先擋：不扣耐久、不掉落 |
| 凋零 | javap：`WitherEntity` 以 `BlockTags.WITHER_IMMUNE` 判斷，再 `World.breakBlock(pos, true, entity)`；`breakBlock` 先掉落、後 `setBlockState`，保護擋下時物品照掉 | 三種方塊加入 `minecraft:wither_immune` |
| 爆炸 | 原版推論：先算掉落、再 `setBlockState` | 抗性 3,600,000，爆炸影響不到 |
| 終界龍 | 原版推論：以 `dragon_immune` 判斷 | 加入 `minecraft:dragon_immune` |
| 活塞、流體 | 活塞 `BLOCK`；完整實心方塊不被流體取代 | 保留 |
| 投影或走廊的方塊 | 挖到就是白拿 | 維度閘門（6.1.7 閘門 1） |
| `/setblock … destroy` | 原版推論：走 `breakBlock(true)`，保護擋下時仍可能掉落 | 管理員指令，列為已知限制（第 14 節） |

#### 6.1.9 降版與相容

- M9 存檔裡的合金方塊，用 M8 build 開時是不認得的方塊 ID（原版推論，未核：載入時變成空氣），外殼會出現破洞（7.5）。README 寫明。
- 新方塊與物品會改變 registry 的數字 ID，client 與 server 必須同版（M7 起本來就要）。
- M6 same-seed 比較的取樣範圍是否含艙體：未核，列為 plan Step 0 的盤點項（[Ctl-fix1-19]）。

### 6.2 權限（不做）

- [Q12] 選項說明原文：「M9 只做等待上限與提示、原地重建、外觀。「任何人都能停用別人的原艙」「全員創造的伺服器任何人都能拆已斷電的艙」留在 README 已知限制；權限的現況、選項與代價寫進 M9 note。」
- [Q27] 選項說明原文：「維持第 12 題「M9 不做權限」，README 的已知限制寫清楚這件事；多人伺服器要防，只能靠伺服器自己的保護外掛或規則。權限留給以後。」
- M9 不做停用與拆除權限，也**沒有排程**到任何 milestone（controller 的決定，M9 note「權限：現況與做法」節 M9 的處理）。取代 M7 v1.6 E :527 與 M8 :791 的「權限屬 M8／下一個 milestone」（第 15 節）。
- README 補寫三點已知限制（README 目前沒有；「留在」讀成「補寫」是 controller 讀法；第三點是 [Q27]、[Ctl-fix1-18]）：
  1. 任何玩家都能停用別人的原艙（停用會讓這座艙所有投影的回家門鎖住）；
  2. 全員創造模式的伺服器上，任何玩家都能拆別人已斷電的原艙；
  3. 多人伺服器上，任何玩家都能挖走別人沒通電、閒置的艙並拿走方塊（也可以先拆掉紅石電源再挖），那座艙在其他宇宙的投影會變成 Dead Chamber；要防只能靠伺服器自己的保護外掛或規則。
- 現況、做過的選項與代價留在 M9 note「權限：現況與做法」節，本文不重複。

## 7. 資料契約

### 7.1 projection ledger schema 2（[D-8]、[D-10]、[D-25]、[D-30]）

檔案：`<save>/data/quantumchamber_projections.dat`（`collapse/ProjectionLedger.java:20-27`）。

- root exact keys 不變：`{SchemaVersion:int, Entries:list<compound>}`。`SchemaVersion` 只能是 1 或 2。
- entry exact keys，依 `Status`：
  - `PENDING`、`COMPLETE`：`ChamberUuid`(UUID)、`UniverseId`(UUID)、`Role`(string)、`ControllerPos`(int[3])、`OutwardFacing`(水平 Direction string)、`Status`（與 schema 1 相同，`:31`）。
  - `SUPERSEDED`：上面 6 個，加 `SupersededBy`(UUID)。
- 驗證（decode 與每次寫出前）：
  - `(ChamberUuid, UniverseId)` 唯一、筆數上限照舊（`:64-71`）。
  - `SchemaVersion=1` ⇔ 沒有任何 `SUPERSEDED`；`SchemaVersion=2` ⇔ 至少一筆 `SUPERSEDED`。
  - `SupersededBy` ≠ 自己的 `ChamberUuid`；同一個 `UniverseId` 裡必須有 `SupersededBy` 那座艙在**同一位置**的紀錄（任何狀態）。
  - 同一位置的非 SUPERSEDED 紀錄可能不只一筆（4.1 的既有不唯一），decode 不拒絕；寫入規則（下一點）不再新增這種情況。
- 寫入規則（`ProjectionLedger.with` 與 `CollapseAuthorities` 的接管寫入）：
  - 新 key：一般寫入只能 PENDING，追加在尾端（照舊）。同一位置已有其他艙的非 SUPERSEDED 紀錄時，`ProjectionLedger.with` 丟 `IllegalArgumentException`（ledger 的不變量）。
  - 既有 key：site 必須相同；只能 PENDING→COMPLETE（照舊）。
  - 接管寫入（新）：在同一份 ledger 上，把一或多筆其他艙在同一位置的 PENDING／COMPLETE 改成 SUPERSEDED（記 `SupersededBy`），並讓本艙在這個宇宙的紀錄成為 COMPLETE：沒有紀錄時直接追加 COMPLETE（只有接管寫入可以讓新 key 直接是 COMPLETE），已有 PENDING 時前進為 COMPLETE，已是 COMPLETE 時不改（4.3 第 3 步）。
  - `SUPERSEDED` 是終態：不能改回、不能再寫。
  - 不刪除 entry（照舊）。
- `CollapseAuthorities.writeProjection` 的前置判斷（[D-30]，技術席 M-7）：在 `:593-605` 之內、呼叫 `ledger.with` 之前，下列情況回 `CORRUPT`（`AUTHORITY_CORRUPT`），不改寫、不丟例外到塌縮流程：要寫的 key 已是 SUPERSEDED；要追加的新 key 落在其他艙的非 SUPERSEDED 紀錄的同一位置（4.3 保證接管先做，推論不可達；防禦）。「已是 SUPERSEDED」的判斷排在既有的 UNCHANGED／ALREADY_COMPLETE 判斷（`:598-599`）之前：傳入的 entry 本身是 SUPERSEDED（例如讀回的紀錄原樣再寫）時也回 `CORRUPT`，不會回 UNCHANGED 讓呼叫端把 SUPERSEDED 交給保護索引（v1.1 技術席 T-M1）。
- 接管寫入的上限（v1.1 技術席 T-M1）：本艙在這個宇宙沒有紀錄、要追加 COMPLETE，而 ledger 已達 `ProjectionLedger.MAX_ENTRIES` 時，接管寫入回 `CORRUPT`（比照 `writeProjection` 的 `CollapseAuthorities.java:601-603`），不呼叫會丟 `IllegalArgumentException` 的建構子（`ProjectionLedger.java:64-71`），不丟例外到塌縮流程；這趟以 `AUTHORITY_CORRUPT` 封存（4.3 第 4 步的 CORRUPT）。
- 呼叫端只把成功的寫入結果（WRITTEN、UNCHANGED、ALREADY_COMPLETE）交給 `ProjectionProtectionIndex.confirmed`（它對其他結果丟 `IllegalArgumentException`，`ProjectionProtectionIndex.java:227-234`）。一般門列的 `HomePassage.convergeProjection`（`collapse/HomePassage.java:463-475`）目前不看結果就交給索引：改成讀到的紀錄是 SUPERSEDED 時略過（不寫、不登記），其他結果不成功時也不登記（第 12 節）。
- 寫出的版本由內容決定（上面的 ⇔）。SUPERSEDED 不會消失，所以一旦寫成 2，之後一直是 2（不降版）。
- 舊存檔讀入：schema 1 照舊讀；M9 寫出的檔，沒有接管過時仍是 schema 1。
- 降版（技術席 M-9）：有接管過（schema 2）的存檔，M8 以前的 build 讀到會判「不支援的 projection ledger schema」（`:129`），投影權威初始化失敗（推論：依 `CollapseAuthorities` 的初始化分類，損壞為 `AUTHORITY_CORRUPT`），保護索引退化（`ProjectionProtectionIndex.java:194-199`）：
  - 所有新的 PREPARE 永久封存（M5§9.3）；
  - `inspectEntry` 一律回 `AUTHORITY_CORRUPT`（`HomeEndpointAuthority.java:62-65`），**所有投影艙都變成未核實**：在平行宇宙的人不能從投影艙出發，也不能經 HOME 門回家。
  - README 要寫明「接管過之後不能用 M8 以前的版本開：所有投影艙會變成未核實，在平行宇宙的人回不了家，新旅程會被永久封存」。
- 保護索引（[D-11]、[D-25]）：`load`（`ProjectionProtectionIndex.java:194-215`）、`confirmed`（`:227-242`）、`protects`（`:269-285`）、`intersecting`（`:257-263`）、`uniqueSite`（`:288-296`）、`projectionController`（`:299-302`）一律不含 SUPERSEDED。新增 `reconcileSite(world, site, confirmedAtSite)`：在同一次 snapshot 替換中，移除索引裡同一位置的全部紀錄、登記 `confirmedAtSite` 中非 SUPERSEDED 的紀錄；只在 server thread；只在權威健康時呼叫；冪等。同一 key 的 Status 只前進的規則（`:240`）照舊（ledger 裡同一 key 也只前進）。
- `CollapseAuthorities.confirmedProjections`（`collapse/CollapseAuthorities.java:540-547`）照舊列全部已確認紀錄（含 SUPERSEDED），由索引過濾。
- 不改：allocation ledger、catalog、discovery、entropy、chamber registry（`ChamberRegistryState` 的 schema 2）。

### 7.2 journal：新的結案原因（[D-4]、[D-5]）

- `HomeSessionRecord.CloseReason`（`persistence/HomeSessionRecord.java:62-63`）在最後追加 `PREPARE_TIMEOUT`。`Seal`、`ExploreSeal`、`RootReason`、`DoorGoal`、`Phase`、`Signal` 不變。HOME 列不使用它（[Q24]）。
- `Evidence` 新增 `PrepareTimedOut(long observedAtGameTime)`（sealed interface 的 permits 加它，`:67`）。
- 編碼（`persistence/HomeJournalCodec.java:137-166`）：`CloseIntent` 的 exact keys 不變（`Kind`、`CloseRevision`=1、`CloseReason`、`ClosedAtGameTime`、`DoorGoal`、`Evidence`）；`Evidence` 為 `{Kind:"PREPARE_TIMEOUT", ObservedAtGameTime:long}`，exact keys。
- 驗證（`HomeSessionRecord.validateClose`，`persistence/HomeSessionRecord.java:244-269`；需要拿到 Explore，簽章由 plan 定）：
  - `PREPARE_TIMEOUT` 只在：RecordVersion 3（有 Explore）、Explore 已選、`Destination=UNIVERSE`、state＝COLLAPSING、全員 Returned、lease 空、RecoveryRequired 空、StopReason 空、passage 時間為 -1、Crossed 空；`DoorGoal`＝OPEN（既有的「非 PARTICIPANT_CLOSED 就是 OPEN」規則，`HomeSessionRecord.java:248`）；`ClosedAt ≥ ObservedAt ≥ CommittedAtGameTime`。
  - M7 列（RecordVersion 2，含 HOME 列）、SOURCE 列（`validateExplore` 已拒絕任何 CLOSE，`HomeSessionRecord.java:240-241`）、PASSAGE_READY、SEALED 一律拒絕。
- `RecordVersion`（2、3）、`ExploreRevision`、`CloseRevision`、journal envelope（schema 6）都不升（[D-4]）。
- 收據：單 SID 收據寫入 CloseIntent（`persistence/HomeReceiptStore.java:91`），`PREPARE_TIMEOUT` 因此會永久留在收據檔；收據的 SchemaVersion（1）不改，exact keys 照舊（V02 加收據的編解碼往返）。
- 預算（`persistence/HomeJournalBudget.java`，[D-5]）：
  - `homeShapes`（`:139-167`）列舉 `CloseReason` 時略過 `PREPARE_TIMEOUT`（M7 列走不到）。
  - `generalShapes`（`:169-196`）的 PASSAGE_READY 迴圈略過 `PREPARE_TIMEOUT`；`Destination=UNIVERSE` 時另加一個形狀：全員 Returned、lease 空、COLLAPSING、timing −1、Crossed 空、CloseIntent＝`PREPARE_TIMEOUT`。SOURCE 不加。
  - `close(r, reason)`（`:198-207`）加 `PREPARE_TIMEOUT` 的證據；它的 `default` 目前會把未知原因當成 `RootReason`（`:205`），沒有這一條時 M7 列的峰值計算會丟例外、整份 journal 寫不出（M8 D-23 的理由）。
  - 成長計算除 `CapacityExceeded` 之外仍不得丟例外（M8§7.6）。
- 舊存檔讀入：沒有 `PREPARE_TIMEOUT` 的列照舊。
- 降版：M8 build 讀到含 `PREPARE_TIMEOUT` 的 CLOSE 列或收據會 fail closed（`CloseReason.valueOf` 與「未知結案證據」，`HomeJournalCodec.java:154-166`）。這種列只在「逾時取消已凍結、收尾還沒完成」之間留在熱 journal；收據只按 SID 精確查找（M7§5.3），M8 build 不會去讀舊收據（推論）。所以實際影響只在「停服時熱 journal 還有這種列」時（推論，未驗證）。
- 舊列的 `TerminalOrigin.PREPARE_TIMED_OUT` 只是記憶體內的參數，不寫入任何檔案（2.3）。

### 7.3 方塊狀態屬性

| 方塊 | 新屬性 | 值域 | 預設 | 狀態數 |
| --- | --- | --- | --- | --- |
| `quantumchamber:quantum_bulkhead` | `panel` | `IntProperty` 0～25 | 0 | 20 → 520 |
| `quantumchamber:chamber_controller` | `lamp` | `IntProperty` 0～5 | 0 | 4 → 24 |
| `quantumchamber:adaptive_alloy`（新方塊） | `deco`、`facing` | `IntProperty` 0～9、`HORIZONTAL_FACING` | 0、north | 40 |

- 舊 chunk 讀入：沒有新屬性的方塊狀態以預設值解碼（原版推論：`BlockState.CODEC` 的屬性欄位缺值用預設；`NbtHelper.toBlockState` 只套用存在的屬性。V18 以兩條解碼路徑驗）。所以舊艙門是未拼好（0）、舊 Controller 是熄滅（0），之後依 5.2、5.3 的時機補寫（「舊艙自動換新外觀」）。
- 降版：M8 build 讀到含新屬性的 chunk，推論會忽略不認得的屬性，門與 Controller 回到 M8 的外觀；同一門格只差 `panel` 的多筆調色盤項目解碼後會變成重複項目，原版是否接受重複項目**未驗證**（技術席 M-9）。README 的降版表把這一列寫成「推論，未驗證，請先備份」。
- 合金是新方塊（6.1.2），屬性是 `deco` 與 `facing`（位置裝飾，文末修訂 R-2）；舊存檔裡沒有它。三種方塊的硬度、工具、掉落等設定不是方塊狀態，不影響存檔格式。
- client／server 同版：屬性數改變與新增方塊、物品都會改變數字 ID，client 與 server 必須是同一版（M7 起本來就要，README :91；[Q13] 選項說明原文「client 與 server 要同版（本來就要）」）。README :91 的狀態數說明要改寫（第 12 節）。
- 新屬性都用原版類別（`IntProperty`、`DirectionProperty`），不用 mod enum（[D-16]）。

### 7.4 不變的格式

- chamber registry（`data/quantumchamber_chambers.dat`）、Controller block entity NBT（`ChamberControllerBlockEntity.java:146-169`）、allocation ledger、catalog、discovery、entropy、單 SID 收據的 SchemaVersion（1）、journal envelope 與 RecordVersion。
- 沒有新的 PersistentState，沒有新的 block entity 欄位。
- 外殼轉換不寫任何權威檔（`ChamberRecord` 沒有材料欄位，6.1.5）。
- 新增的 data pack 資源（不是存檔格式）：3 個配方、3 個掉落表、3 個配方書進度、4 個方塊 tag（6.1.4）。

### 7.5 舊存檔與降版總表

| 存檔內容 | M9 讀入 | 之後用 M8 build 開 |
| --- | --- | --- |
| M8 存檔（無新屬性、ledger schema 1、無新原因、基岩外殼） | 照舊；外觀依 5.2、5.3 補上；外殼依 6.1.5、6.1.6 轉成合金 | 可以 |
| M9 存檔，沒有接管過、熱 journal 沒有 `PREPARE_TIMEOUT` 列、沒有任何合金方塊 | — | 推論可以（新屬性被忽略，外觀回到 M8）；未驗證，請先備份 |
| M9 存檔，接管過（ledger schema 2） | — | **不可以**：投影權威判為損壞，所有投影艙未核實（7.1） |
| M9 存檔，熱 journal 有 `PREPARE_TIMEOUT` 的 CLOSE 列 | — | **不可以**：journal fail closed（7.2） |
| M9 存檔，有任何合金方塊（新蓋的艙、已轉換的外殼或投影） | — | **不可以**：原版推論（未核），不認得的方塊讀成空氣，外殼出現破洞、艙變成結構不完整（6.1.9） |

[Q9]、[Q11] 的選項說明寫「存檔不能再用 M8 版開」。實際上 M9 開過的存檔，只要有一座閒置的已登記原艙，登記或第一次協調時外殼就轉成合金（6.1.5），所以幾乎所有 M9 存檔都不能再用 M8 開（推論）。上表仍分列各種原因，讓 README 說得清楚哪一種會壞成什麼樣（[D-10] 仍讓 ledger 只在接管時升版：它在 M8 的後果比破洞更隱蔽）；表中標「推論、未驗證」的列照實寫，並維持「升級前備份整個世界」的建議。

## 8. 技術設計決定與理由

| ID | 決定 | 理由 | 替代方案（不採用） |
| --- | --- | --- | --- |
| D-1 | 逾時以 server tick 計，起點是 PREPARE 段開始的 tick，只在記憶體，離開 PREPARE 或重啟就重新起算；不提供設定項。只適用舊列與一般門列。 | 與既有 600 ticks WARN 同一個時鐘與起點（舊列）；PREPARE 的進度本來就不持久化、重啟後重新推導（`CollapseService.java:1328-1343`）；不必動 journal。WAITING 時門是一般狀態，不困人，重新進入要玩家走出再走進（邊緣觸發，`EntryWatch.prime`，`CollapseService.java:540`；`HomePassage.java:658`），所以重新計時不會被系統自己反覆延長。 | 把 deadline 存進 journal（新欄位、新版本、所有寫入路徑都要帶）；用 game time（`/tick freeze` 會停）；跨段累計（WAITING 期間不困人，累計會讓重新進艙的玩家馬上被取消）。 |
| D-2 | 每個 PREPARE tick 先判斷逾時；取消在寫出前被拒或寫出失敗而 journal 還原時，這個 tick 照常推進，取消依**獨立的** per-SID 退避（200→12000）重試；寫出結果不明時這個 tick 停止推進。 | 與「參與者關門被拒時，準備照常」一致（`OriginDoors.terminateByDoor` 被拒時不改門；`HomeClosure.latch` 沒 checked 時不改門）；不新增「逾時待取消」的子狀態；獨立退避不會讓一般門列進 `PAUSED`（`HomePassage.prepareStep` 以 `state.backoff` 判斷 PAUSED，`:620-623`），也不影響舊列 READY 重試的退避（`track.backoff`）。寫出結果不明時 journal 已不是這個 tick 開頭讀到的列，繼續推進會以過時的 view 跑門與 READY（技術席 M-5）。 | 逾時後停止準備、交還門，等取消成立（多一個狀態，取消一直寫不成時這趟也卡住）；每 tick 重試（寫入失敗時每 tick 一次 checked flush）。 |
| D-3 | 舊列逾時沿用 M5 唯一的 checked 終局 API，新增記憶體內的 `TerminalOrigin.PREPARE_TIMED_OUT`（判定同 `PREPARE_DOOR_CLOSED`）；門目標 `OPEN_AFTER_TERMINAL`；終局確認後設原艙 latch（M7 v1.6 A 上鎖事件 5）。 | 舊列的終局本來就不留收據、不寫原因（`SessionRecoveryState.java:693-719`），不必動 schema5；另立 `TerminalOrigin` 讓 log 與測試分得出是逾時。上鎖直接落實 [Q9]「要再出發得重新關門，和自己關門取消一樣」：舊列參與者自己關門本來就上鎖（M7 v1.6 A 事件 1，`S7:425`）；一般門列每種 CloseReason 都上鎖（事件 4）。 | 沿用 `PREPARE_DOOR_CLOSED`（log 與測試分不出）；不上鎖（與 [Q9]、舊列自己關門、一般門列都不一致）。 |
| D-4 | 一般門列逾時新增 `CloseReason.PREPARE_TIMEOUT`＋`Evidence.PrepareTimedOut`，經 T4 檔 `HomeClosure` 的新事件入口 mint；只限 RecordVersion 3、`Destination=UNIVERSE`、COLLAPSING；DoorGoal OPEN；不升任何版本號。取代 M8 D-23、V01 的「`CloseReason` 不加值」。 | 一般門列的終局只能經 `HomeClosure`（M8 D-5）：門、checkpoint、收據、移除的交接只在那裡；`HomeClosure` 規定「無事件的 {@link #step} 不補造 actor、時間或訊號」（類別說明，`HomeClosure.java:59`），所以要一個由 `HomePassage` 觸發、帶觀察時間的事件入口，比照 `onEntryStopped`（`:284-302`）。M8 D-23 擔心的峰值迴圈例外由 D-5 處理。嚴格 decoder 對未知 enum 與未知證據本來就 fail closed，不必另升版本。 | `HomePassage` 自己移除列（繞過收據與門的交接）；借用 `PARTICIPANT_CLOSED`（沒有 actor，違反上述規定）；把原因放在 Explore（Close 是 Home 的欄位，要多一套結案驗證）。 |
| D-5 | 預算的峰值列舉依版本與目的地加入或略過 `PREPARE_TIMEOUT`（7.2）。 | 共用 enum 加值後，`homeShapes` 與 `generalShapes` 不改就會建出不合法的形狀而丟例外，整份 journal 寫不出（M8 D-23 的理由，`HomeJournalBudget.java:149`、`:182`、`:205`）。 | 不列舉新原因（預留可能不足，違反 M7§5.1 的預留不變量）。 |
| D-6 | 等待提示：舊列與一般門列分 5 類；PREPARE 段開始滿 200 ticks 才第一次送，之後每 200 ticks；只送艙內參與者；只在 PREPARE 擁有門時送。 | 正常的準備通常在數秒內完成（推論），一開始就送會每趟都閃一下；與被拒提示同為約 10 秒（[Q10]）；門交還期間關門不會取消，提示會說錯；艙內的人才在等、才能關門取消。log 的字串是中文 debug 文字，直接顯示不合 translatable 規則（M7§11）。TAKEOVER 與 CONFIRMING 分開，讓「舊艙還有旅程」的字句只在那種情況出現（規格席 M-3；設計原則「顯示真相，不猜理由」，研究稿引 `G:298-300`）。 | 一進 PREPARE 就送；送給全部參與者；直接顯示 log 原因。 |
| D-7 | 被拒原因經 gateway 的「讀一次」查詢交給協調器；`StartResult` 不改；5 類，其餘競態不提示；以維度 key＋座標去重，類別改變或滿 200 ticks 才重送。投影艙的 `homeEntryCheck` 與 `admitHomeStart` 分開回報原因，判斷與副作用不變。 | 原因在延後刷新的 `start` 之後才知道（研究稿；`ChamberPowerCoordinator.java:264-272`）；不改 enum 就不必動 testmod 對 `start` 的鉤子；競態下一次刷新就消失，提示反而誤導。 | `StartResult` 改成 record（牽動 testmod 與 JUnit fake）；關門當下同步預檢（重複一次出發檢查，違反「不改出發邏輯」）。 |
| D-8（v1.1 修改） | 接管只限同一位置；被接管的紀錄改成 SUPERSEDED（不刪），本艙的紀錄在同一筆 checked 寫入中**一律成為 COMPLETE**（追加或由 PENDING 前進）；之後一律走修復。一般寫入的新 key 不得寫在已被其他艙占用的位置。 | [Q11]、[Q19] 的「艙內東西保留」「不會壓死人」對所有接管成立（[Ctl-fix1-2]）。現有的修復路徑正好做到「艙內保留、只補外殼、Controller 與門、只在要寫的格上等人、不致死、寫了格就 checkpoint 後才 READY」，不必新寫法（修復寫 0 格時的 checkpoint 由 [D-42] 補上，v1.1 技術席 T-I1）；COMPLETE 本身就是持久的「走修復」記號，重啟後不會改走第一次寫入而清空艙內。單筆寫入沒有「舊紀錄還在、新紀錄已寫」的中間狀態；保護從舊紀錄無縫轉到新紀錄。不刪 entry 維持 ledger 的既有原則（`ProjectionLedger.java:21`）。 | v1.0 的「狀態等於被接管者」（被接管者只有 PENDING 時走第一次寫入，會清空艙內、Controller 不在時致死，規格席 I-3）；新寫法 TAKEOVER（PENDING 但不清 interior，要另存標記）；刪掉舊紀錄（違反不刪除，也失去追溯）；直接改寫舊紀錄的 ChamberUuid（key 不可變）。 |
| D-9 | 接管判定三態：可接管／要等（TAKEOVER 或 CONFIRMING）／衝突；舊艙只剩已確認的永久封存列時視為「沒有進行中旅程」。 | [Q18] 所選說明原文「已確認的永久封存紀錄不算進行中；只要舊艙沒有其他還在跑的旅程，就可以接管。還在跑的旅程（例如有人在走廊或通道）仍要等它結束，這段等待算在 5 分鐘上限內。」已拆除艙的一般門旅程會照常走完（M8 第 6 節），期間它的外殼不能被接管；改成技術等待，由 5 分鐘上限收尾，而不是永久封存（M5 :554 原本的處置，第 16 節 B.11）。 | 只要有任何列就不接管（[Q18] 未選）；要等改成封存（暫時情況變成永久封存）。 |
| D-10 | ledger 只在有 SUPERSEDED 時寫成 schema 2。 | 沒有接管過的 M9 存檔仍能用 M8 開（推論）；M8 讀到 schema 2 不會拒絕開服，而是把投影權威當成損壞、所有投影艙未核實（7.1），影響比拒絕開服更隱蔽，所以盡量不要無故升版。SUPERSEDED 只增不減，版本由內容決定也就不會降。 | 第一次寫入就升 2（所有 M9 存檔都不能回 M8，且後果隱蔽）。 |
| D-11 | 保護索引與所有查詢忽略 SUPERSEDED。 | `uniqueSite` 在同一位置兩筆時回空，不忽略就會讓接管後的投影未核實；索引是熱路徑，以不可變快照發布（`ProjectionProtectionIndex` 的既有做法）。 | 索引保留舊紀錄只做辨識（`uniqueSite` 仍不唯一）。 |
| D-12 | 被接管的舊艙的列對那座外殼沒有門權威；B 門查找與 `HomePassage` 的門動作只認目前擁有該位置的艙。 | 舊艙的永久封存列若以那座外殼為 Entry，`homeSessionAt` 依座標找列、回第一筆（`OriginDoors.java:520-529`），可能拿到舊列，讓新艙的參與者關門變成一般開關；開服時舊列還可能把新艙通道的量子膜改成關門（`HomePassage.startupSealedDoor`）。比照 M7 v1.6 D 的座標門權威。 | 不處理（接管後新艙的門可能被舊列改動）。 |
| D-13 | 已拆除艙的永久封存列，開服提醒改為 INFO 並說明原艙已拆除；解除提示改寫成接管後成立的字句，並寫明同一位置、同一朝向。 | [Ctl-1]、[Ctl-2] 的落實；等級 INFO 是 controller 的決定（[Ctl-fix1-3]：原艙已拆除之後不需要管理員處置，每次開服記 ERROR 會誤導）；字句依 [Q17]。保留既有測試依賴的兩段字句。 | 維持 ERROR、只改字句。 |
| D-14 | 門板 `panel` 為 0～25，col 依世界座標沿門平面軸遞增；模型南／西面貼 tile(r,c)、北／東面貼 tile(r,4−c)。 | 一個屬性同時讓艙外與艙內都看到正確、不鏡像的整面圖，不必加朝向屬性（加朝向會讓狀態數 ×2 或 ×4）；概念圖的十字左右對稱，但角落等細節不對稱時也正確（研究稿指出 local x 編號從艙內看會左右顛倒）；技術席以 1.21 預設 UV 驗算四個方向都正確。 | local x 編號（艙內看顛倒）；加 `facing` 或 `axis` 屬性；客戶端依鄰格推算的自訂模型（[Q13] 未選）。 |
| D-15 | 拼板寫入時機：玩家開關整面門之後（原版維度與動態宇宙世界）、供電協調（已登記原艙、已核實或 Dead Chamber 投影）、投影寫入；一律授權寫入、`ProjectionWriter.FLAGS`；不改門切換的 mutator 字面。 | 對應 [Q13] 選項說明的「開關門、接上電或投影修復」與「舊艙和投影艙會自動補上」；協調器每 20 ticks 就會刷新，補寫只在不符時做一次；門切換 mutator 的字面受 `MembraneStateTest` 守門（`:611-614`），另起一趟拼板就不必放寬那條守門；排除走廊世界，走廊入口艙的 `panel` 才恆為 0（技術席 M-4）。 | 只在註冊時寫（未登記的艙開關門後不會拼好）；把拼板塞進門切換的 mutator（要改守門測試的字面）。 |
| D-16 | `panel` 與 `lamp` 都用原版 `IntProperty`，不用 mod enum。 | M6 的 canonicalizer 測試以「`chamber_controller` 只有原生 property 類別」當作 source check 唯一防線的 fixture 前提（`Minecraft121SettingsCanonicalizerTest.java:1474-1486`）；mod enum 會讓 Controller 在 property 步驟就被拒，那條證明失去 fixture。`propertyDomain` 只接受四種原生類別（`universe/Minecraft121RegistryLeafContracts.java:208-217`），`IntProperty` 在內。 | `EnumProperty<ChamberLamp>`（blockstate JSON 較好讀，但要另找 fixture，屬縮小驗收時要先問）。 |
| D-17 | 燈號只在 `refreshNow` 呼叫過 `changeState` 的分支、在 `changeState`（原艙分支在保護協調與量子膜正規化）之後寫，依燈號值不同才寫；Dead 經 gateway 查，只在投影、`next`＝INVALID 時查。 | 寫在 `changeState` 裡會讓 `refreshNow` 的事後核對失效（5.3）；提早 return 的分支沒有 `next`、Controller 可能不一致（技術席 M-2）；Dead Chamber 時 `ChamberState` 可能一直是 INVALID（例如原本沒電、之後 A 被拆），依 `ChamberState` 改變才寫就漏掉；chamber package 不 import collapse（既有 `ChamberCollapsePort`／gateway 的分層）。 | 寫在 `changeState`；另立排程刷新燈號（多一條寫入路徑）。 |
| D-18 | `ProjectionWriter` 的 Controller 格只比方塊與 `FACING`（忽略 `lamp`）；門格比對含 `panel`（目標帶位置）。 | 協調器會在投影寫入之後改燈號；若照舊逐格 `equals`（`:186-190`、`:203-214`），修復與 checkpoint 前後的再驗會一直把燈號改回 0，`written>0` 又多做一次全伺服器 checkpoint，可能每段 PREPARE 都卡在「一直被改動」。門格的位置是固定目標，比對它才能讓修復補上拼圖。外殼格的目標是文末修訂 R-3 的表（固定目標，6.1.6），照舊逐格 `equals`，修復因此也補上裝飾。 | 以目前燈號為目標（第一次寫入時燈號不確定）；完全忽略 Controller 的屬性（`FACING` 錯了要修）。 |
| D-19 | 光照初值：Controller 0／6／9／12／15／3；門板十字上的 9 格在關門且拼好時 7，其他 0；截圖確認時可調。 | [Q14] 題目寫「控制器依燈號發光（熄滅時不發光）」與「關著且已拼好的門給中等亮度」，[Q7] 寫「讓門板中心與控制器發出光照」：只讓十字（門板中心）的格發光，整面門仍是中等亮度，光源數從 25 降為 9。 | 25 格都發光（光源較多）；門板不發光（不符 [Q7]）。 |
| D-20 | 資源檔名、state→模型對應與 texture 變數名由本文固定（含合金，5.5）；圖素、幾何細節、光照值與合金變化圖的張數在材質門檻內可調；通用面板與回家門的既有模型不改；燈條畫在 Controller 正面左右，底面要不要畫在截圖時決定，不畫往艙內的那一面。 | 測試需要固定的對應與檔名（V18）；[Q6] 是「看截圖再改」，改的是圖；不改既有模型就不必改 `homeModelIsTheBulkheadModelWithOneExistingTextureSwapped`（`MembraneStateTest.java:536-555`）；Controller 往艙內的那一面貼著天花板外殼格（local (3,6,1)，`ChamberGeometry.isShellCell`，`:49-54`），被剔除、看不到（技術席 M-3）；底面貼著門板最上排的中間格，只在開門時從門口仰看得到。 | 由實作自由命名（測試無法固定）；改通用面板與回家門為新材質（多改一條既有測試，[Q13] 寫走廊門「維持」）；畫在內側面（看不到）。 |
| D-21 | 試玩版在最終 code pin 的完整回歸與同 SHA CI 通過之後、合併 main 之前，以 release JAR 打包到 repo 外（11.4）。 | [Q3] 選項說明原文「M9 合併 main 前，用最終版本打包 release JAR 與說明，放在 repo 外的資料夾（比照 M6 的 QC-test-builds）」。 | 每片都出（中間版本玩法不完整）。 |
| D-22 | 原生（跨 JVM）只新增一條 M5 collapse 鏈「接管之後重啟」；一般門列逾時的 CLOSE 縫隙沿用既有的一般門列 CLOSE 縫隙列（M8 V16），不新增 `m7-home` 原生列。 | `HomeClosure.converge` 與結案原因無關，既有縫隙列已涵蓋改門、checkpoint、收據、移除；`m7-home` 原生列的登記在 T4 testmod `M7HomeClosurePhases.rows()`，新增列要改 T4 檔；接管後重啟要驗的是 ledger schema 2 與索引在開服時的建立，只有跨 JVM 才走得到。 | 為逾時新增 `m7-home` 原生列（改 T4 testmod，要另問）。 |
| D-23 | 新 GameTest 放所屬類別的段（11.1 各列標明）；plan 估算各 M7 段與 default、M5 GameTest run 的 CI 秒數：任一 M7 段可能超過約 450 秒的回報線時，依 [R⑦] 先問再加段；default 或 M5 run 可能逼近 Windows default 步驟 45 分鐘上限時，同樣先問（放寬時限、加段都要問），不自行調整。 | M8 note「沿用 M7 的常駐規則」與 AGENTS「M7 驗證分段與新案放段」段的放段原則。M8 期間的 CI：M7 各段 123～396 秒、default GameTest 649～1412 秒（M8 note :239、:325、:417、:445、:446、:470、:522；Windows default 步驟上限 45 分鐘＝2700 秒）（規格席 M-12）。 | 直接加段（加 CI 段要問）。 |
| D-24 | 「出發被拒」與「等待提示」的字句由起草者撰寫（第 10 節），其中三句直接取自選項說明。 | 完成定義 (a) 要「看到」；M7 T7-2、M8 D-16 有 controller 撰寫字句的前例。 | — |
| D-25 | **site 對齊**：每次 `project` 在讀到已確認的 ledger 之後，以 ledger 中同一位置的紀錄對齊保護索引中同一位置的紀錄（`reconcileSite`，冪等）；接管寫入確認後再對齊一次。 | 技術席 C-1：接管寫入 WRITE_FAILED 時 roll-forward 保留新內容，收斂後磁碟已是新內容，索引卻沒有入口移除舊紀錄，重試會被 `conflict` 判成 `PROJECTION_CONFLICT`。以「確認過的 ledger」為準在重試的入口對齊，涵蓋 WRITE_FAILED、收斂與任何漂移；只處理同一位置，熱路徑不讀 ledger；不必讓 `CollapseAuthorities` 持有索引。 | (a) 在 `CollapseAuthorities` 收斂成功時通知索引（`CollapseAuthorities` 不持有索引，要新增 listener 接線，改變 M5 索引由呼叫端登記的既有模式；收斂可能發生在任何呼叫點）；(c) `conflict` 與 `uniqueSite` 每次另讀 ledger 排除 SUPERSEDED（把 ledger 讀取放進核實的路徑）。不採 (a) 的代價：接管寫入未確認到本艙下一次準備或重啟之間，索引仍是舊艙的 COMPLETE，那座外殼照舊受保護、照舊顯示 Dead Chamber（第 14 節）。 |
| D-26 | 接管寫入確認之後重讀 `known`，接管成立時不走 ABSENT 的實體交叉檢查。 | 技術席 I-1：`known` 在 `:194` 只讀一次；沿用舊的 ABSENT 會讓實體交叉檢查看到舊外殼的 Controller 而 `PROJECTION_CONFLICT`。 | 明確跳過 `:203-214`（等價，但讀回比較不會漏掉其他依 `known` 的分支）。 |
| D-27 | 經 Controller 關門而同一 tick 出發被拒時，`onUse` 不送艙體字句，只在這位玩家沒有在同一個 tick 由協調器收到時對他送被拒的 key（v1.2 補明，v1.1 技術席 T-M5）；協調器把被拒類別連同 tick 與這個 tick 實際送出的對象記在去重紀錄上。 | 技術席 I-3：延後刷新在 `deferActivation` 的 finally 同步執行（`ChamberPowerCoordinator.java:390-401`），之後 `onUse` 送「條件已齊，等待啟動。」，同一 tick 蓋掉 M9 的提示（M8 H05 同類）。查同一 tick 的記錄，不論去重是否送出，按 Controller 的人都看到原因。 | 把被拒提示記進 `consumeClosedDoorNotice` 的同一份記錄（目前只記一位玩家，被拒提示有多位收件者，而且去重沒有送出時不成立）。 |
| D-28 | HOME 列 PREPARE 送等待提示（ROOT、CONFIRMING 兩類），時機、對象、擁有門的條件與舊列相同；不設上限、不加結案原因；只在 `HomePassage` 內以它已算出的結果分類。 | [Q24] 所選說明「等待時在畫面下方提示在等什麼，並告訴你「關門可以取消」；不會自動取消，A 一恢復就照常回家。」分類只用 `entryCheck`、`leaseFull`、`checkWaiting`、`checkRoot` 的結果，`HomeRootTickets` 只用既有的 public `acquire`、`full`、`close`，不改任何 T4 檔（讀碼：`HomePassage.java:667-669`）。 | 為了說明「為什麼取不到票」在 `HomeRootTickets` 加查詢方法（改 T4 檔，要另問；而且玩家不需要分這麼細）。 |
| D-29 | 舊列的逾時取消經 H3 收斂成移除時，同一個 server instance 記得「這是逾時發起的取消」，就補設原艙 latch；重啟之後才收斂的不設。 | 技術席 M-6：收斂成移除這一路原本不呼叫 `latchRearm`，[Q9]「要再出發得重新關門」在這條路不成立。記憶體的標記在重啟後遺失，比照 M7 v1.6 A 事件 1 的已知 crash 窗口。 | 收斂成移除一律上鎖（無法分辨收斂的是不是逾時取消）；不處理（第 14 節多一個窗口）。 |
| D-30（v1.2 補充） | `CollapseAuthorities.writeProjection` 在呼叫 `ledger.with` 之前，對「寫到 SUPERSEDED 的 key」與「新 key 落在其他艙占用的位置」回 `CORRUPT`；SUPERSEDED 的判斷排在 UNCHANGED／ALREADY_COMPLETE 之前。接管寫入在 ledger 上限時也回 `CORRUPT`。`HomePassage.convergeProjection` 讀到 SUPERSEDED 時略過，只登記成功的結果（7.1，v1.1 技術席 T-M1）。 | 技術席 M-7：`with` 丟的 `IllegalArgumentException` 不會轉成 `CORRUPT`，會一路丟到塌縮流程的 tick（每 tick 一則 WARN、不封存）。前置判斷讓違反時以既有的結果狀態處置（封存），4.3 保證正常流程不可達。v1.1 技術席 T-M1：一般門列的 `convergeProjection` 每個 tick 對每一列（含永久封存）都會跑（`HomePassage.java:237-240`），由未確認轉為已確認時把本列讀到的紀錄交給 `writeProjection` 再交給索引；被接管的舊艙若留有以那個宇宙為目的地的列，讀到的是 SUPERSEDED：判斷排在 UNCHANGED 之後會回 UNCHANGED 而把舊紀錄加回索引（`uniqueSite` 再次不唯一），排在之前則回 CORRUPT 而讓索引丟例外、`CollapseService` 每次記一則帶 stack 的 WARN（`CollapseService.java:279-284`）；所以判斷排在前面，並讓 `convergeProjection` 略過 SUPERSEDED。上限：`ProjectionLedger` 的建構子在超過上限時丟例外（`ProjectionLedger.java:64-71`），接管寫入比照 `writeProjection` 先判斷。 | 維持呼叫端錯誤、由 4.3 保證不可達（違反時沒有出口）；讓 `confirmed` 收 SUPERSEDED（舊紀錄回到索引）；`convergeProjection` 改成做 site 對齊（較完整，但改了 M8 的收斂行為，超出這個 finding 的需要）。 |
| D-31 | 新增合金 `quantumchamber:adaptive_alloy`；合金、艙門、控制器的屬性照 6.1.2（硬度 25、抗性 3,600,000、需鐵鎬、掉自己、wither 與 dragon 免疫、不再 `Settings.copy(BEDROCK)`）。controller 的決定（[Ctl-fix1-11]）。 | [Q22]、[Q23]「挖了會掉回方塊」；研究稿二 4.1～4.3：屬性越少，`ProjectionWriter` 的逐格比對越單純（[Q28] 之後加 `strip`；v1.4 改成 `deco`、`facing` 兩個依位置固定的屬性，[D-45]）；抗性與免疫擋住掉落的複製漏洞（javap）；`Settings.copy(BEDROCK)` 會複製空掉落表。 | 合金帶更多外觀屬性（投影要算確切目標）；只加 loot_table 不改 Settings（不會掉落）。 |
| D-32 | 結構判定永久逐格接受基岩與合金（可混）。controller 的決定（[Ctl-fix1-12]）。 | 研究稿二第 8 節：當機的混合外殼、轉不到的艙、T4 testmod 用基岩建 A；只接受合金會讓困在舊投影裡的人回不了家。 | 期限之後只接受合金（要全宇宙強制轉換、改 T4 檔、處理永久封存艙）。 |
| D-33（v1.2 修改） | 舊原艙的外殼由供電協調器在 `reconcile` 之前轉換：presence NONE 而且 OFF 或 POWERED，或永久封存已依 M7 v1.6 D 解除（與 `releasesPermanentSeal` 相同的即時條件：實際電位 LOW、已停用、`permanentlySealedOnly`；presence 是 COLLAPSE 或 BUSY，[Ctl-fix2-2]；不讀 registry 的 power state，v1.2 技術席 T2-M1）；換基岩格、補裝飾格的 `deco`、`facing`（文末修訂 R-5）；不寫權威檔、不 checkpoint。controller 的決定（[Ctl-fix1-13]、[Ctl-fix1-20]）。 | 研究稿二第 5 節：新登記與閒置的艙在出發前就轉好；旅程中 A 的外殼不變，M7、M8 的「A 不變」在旅程中照字面成立；冪等、當機只留混合外殼。[Ctl-fix1-20]：[Q23]「已經用基岩蓋好的舊艙要轉換成合金」沒有排除封存的艙；解除之後轉換不影響 HOME 核對、Dead Chamber 判定與門權威（第 16 節 B.16 的核對）。[Ctl-fix2-2]（v1.1 技術席 T-M2）：只有 HOME 列或一般門列的封存時 presence 是 BUSY，M7 v1.6 D 的解除在 BUSY 分支同樣成立（`ChamberPowerCoordinator.java:224`），只寫 COLLAPSE 會讓這種艙永遠不轉；(4b) 不會在旅程進行中成立（6.1.5）。起草者補充：log 一座艙一則 INFO、例外 WARN 不擋協調。 | 開服時全掃（要載入所有原艙）；旅程中也轉（改 A）；永久封存的艙到拆除重建才轉（v1.1 初版的讀法，與 [Q23] 不合）；(4b) 只認 COLLAPSE（v1.1 的寫法，漏了 HOME 列與一般門列的封存）。 |
| D-34 | 舊投影的外殼：`ProjectionWriter` 的目標改合金（修復時轉，至多多一次 checkpoint；協調器先轉時不多做，v1.1 技術席 T-M3），加上協調器的投影分支轉換已載入、已核實或 Dead、COMPLETE 的投影；不強制載入宇宙。controller 的決定（[Ctl-fix1-14]）。 | 研究稿二第 6 節：兩條路徑朝同一目標、可互換；不再被造訪的 Dead Chamber 與困人外殼也會在載入時換。 | 逐一載入每個宇宙的投影掃一遍（動 M6 lifecycle、chunk ticket 與存檔 IO）；離線改 region 檔。 |
| D-35（fix1 追加改寫；v1.4 由 D-45、D-46 取代） | 依位置的外殼裝飾只做 Controller 左右兩格的燈條（[Q28]）：合金加原版 `BooleanProperty` `strip`（預設 false），只有 local (2,6,0) 與 (4,6,0) 的目標是 `strip=true`；寫入時機比照 `panel`：舊原艙轉換（6.1.5）、協調器的投影分支（6.1.6）、投影寫入（第一次寫入與修復）；掉落永遠是一般合金；燈條格的模型四個側面都畫燈條、上下是合金，只有朝外那一面看得到，不需要朝向屬性。其餘外殼以 2～4 張隨機 variant 錯開。 | [Q28] 所選說明「控制器左右各 1 格合金畫紫色燈條，其餘外殼是同一種合金。做法和門板拼十字一樣：伺服器把「這格是燈條」寫進方塊，舊艙轉換、投影修補時一起寫。」用 Boolean 而不是位置編號：只有兩格、兩格同一張圖，不需要分左右。原艙的燈條只在外殼轉換的條件下寫（presence NONE 或已解除的永久封存），所以旅程中 A 的外殼照字面不變；玩家用合金新蓋的艙在登記的同一次刷新就有燈條。燈條格的側面剔除是推論（左右是外殼格與 Controller、往艙內是天花板外殼格），以材質截圖確認。 | 燈條依 `lamp` 變色（要在旅程中寫 A 的外殼格，也要多一個多值屬性）；燈條用位置編號（`IntProperty`，狀態數更多）；加朝向屬性（狀態數 ×4）；燈條在原艙協調時不論 presence 都補寫（旅程中會寫 A 的外殼）。 |
| D-36 | 生存挖掘：6.1.7 的定義；維度閘門 `calcBlockBreakingDelta`、玩家閘門 `PlayerBlockBreakEvents.BEFORE`、控制器的 `AttackBlockCallback` 改為條件成立時 PASS（v1.2 擴及三種方塊、client 分支一律 PASS，見 [D-43]）；生存拆控制器重用 `dismantleOrigin`。controller 的決定（[Ctl-fix1-15]）。 | [Q23]「只有沒通電、沒在使用中的原艙才挖得動」「投影艙一律挖不動」；研究稿二第 7 節與 4.2：`mayMutate` 正好表達「已核對的 OFF 或不在任何已登記範圍」；維度閘門讓 client 與 server 一致、不依賴索引健康；`BEFORE` 在扣耐久之前；`dismantleOrigin` 先判後改，不留孤兒紀錄。 | 只靠保護擋 `setBlockState`（扣耐久、凋零複製）；原版 `removeBlock`＋`mutateController` 事後清（先改後判）。 |
| D-37 | 三種方塊在非原版維度不能放置，所有遊戲模式（含創造模式）都一樣，對放置的玩家送 `m9.place_refused`。不能放置是 controller 的決定（[Ctl-fix1-15]；含創造模式是 [Ctl-fix2-4]）；提示是起草者的提案。 | 研究稿二 4.4：平行宇宙與走廊裡挖不動，放了就收不回；宇宙裡蓋的艙本來就不會成為原艙；提示讓玩家知道為什麼放不下（完成定義 (a) 要「看到」）。 | 允許放、允許挖「不在投影範圍內」的格（要給索引加查詢、處理 PENDING／SUPERSEDED／退化）。 |
| D-38（v1.4 由 D-49 取代） | 走廊（走廊頁與入口艙）外殼維持基岩。controller 的決定（[Ctl-fix1-15]）。 | [Q13] 走廊不改；M2 的基岩斷言；結構判定接受基岩。 | 走廊也換合金（牽動 M2 大量固定測試）。 |
| D-39 | 配方照 [Q25]（6.1.4 的三個有序配方）；配方書用隱藏的 recipe 進度，拿到紫水晶碎片解鎖合金、拿到合金解鎖艙門與控制器；不擋合成。進度的做法是 controller 的決定（[Ctl-fix1-17]）。 | [Q26] 所選說明「配方隨時都能用，配方書在你第一次拿到關鍵材料（例如紫水晶碎片、合金）時才出現對應的配方」；原版做法（原版推論，研究稿二 11.4）。 | 進度分頁、硬門檻（[Q26] 未選）。 |
| D-40 | 生存挖掘在原版維度被拒時送新的 `m9.mine_refused`「這座艙還有電、正在使用中，或還在核對狀態；斷電並等旅程結束後才挖得動。」（非原版維度改送 [D-44] 的另一句）；創造模式拆除的既有字句不變；`dismantle_requires_creative` 不再由生存送出（key 保留）。 | controller 採用「重用既有字句」的前提是它說得通（[Ctl-fix1-22]）；核對後 `maintenance.dismantle_not_returned`「請先斷電並等待載入協調與返還完成。」在「已斷電、但同艙另一端有旅程」的情況說不通（玩家已斷電，等的不是返還，而是那一趟旅程），也沒有 [Q23] 的「使用中」；所以新增一句涵蓋有電、使用中、還沒核對三種原因。 | 重用 `dismantle_not_returned`（上述情況會說錯）；新增 `maintenance.dismantle_in_use`（只講拆控制器，不涵蓋挖外殼與艙門）；不送提示（玩家以為壞了）。 |
| D-41（fix1 追加；v1.4 由 D-47 取代，光照 7 照舊） | 燈條格 `strip=true` 的光照 7（與門板十字相同的中等亮度），一般合金 0；明亮的紫色材質；截圖確認時可調。 | [Q7] 選項說明原文「用亮色材質，再讓門板中心與控制器發出光照（照亮周圍）」與 [Q28] 的「紫色燈條」：燈條是發光的裝飾，比照 [Q14] 題目「關著且已拼好的門給中等亮度」給同一個中等值；每座艙只多 2 個光源。燈條沒有狀態，不隨艙的狀態變亮變暗（狀態由 Controller 的燈號表示）；未登記的艙還沒有燈條，所以已登記或投影的艙才會亮。 | 燈條不發光（只靠明亮材質，暗處看不到）；燈條隨燈號變化（見 D-35 的替代方案）；更亮（12 以上會融化附近的雪與冰，原版推論）。 |
| D-42（fix2；v1.3 補設定時機） | **接管後一定 checkpoint**：接管寫入的結果是 WRITTEN 或 WRITE_FAILED（接管的內容進了 ledger 的 `current`）時，把（本艙 UUID, 宇宙 UUID）記入「接管後還沒 checkpoint」的記憶體集合（寫入之前就被拒的結果不設，4.3 第 4 步；WRITE_FAILED 是 v1.2 技術席 T2-I1 補的）；集合在 server instance 層，兩個 `DestinationPreparer`（`CollapseService.java:190` 與 `HomePassage.java:164` 各建一個）共用（位置由 plan 定，例如 `CollapseAuthorities` 旁）。`project` 在修復寫 0 格時，`session.uncheckpointed` 為真**或**記號存在，都走 `:262` 之後的 checkpoint、再驗與驗證；驗證寫 0 格（`:289`）時清除記號。不持久化；所有接管一律適用（被接管者有 COMPLETE 時也一樣）。controller 的決定（[Ctl-fix2-1]，原文以 note 為準，A.30）；記號跟著投影而不是 session 是起草者的落實，**controller 已採用（2026-12-10）**。 | v1.1 技術席 T-I1：修復寫 0 格的捷徑（`DestinationPreparer.java:246-249`）的前提是「COMPLETE＝方塊已在當初那一次 checkpoint 存下」，接管把 PENDING 的舊外殼直接當成 COMPLETE，前提不成立。只設 `session.uncheckpointed=true`（`SessionProgress` 每個 session 一份，`CollapseService.java:1221`、`HomePassage.java:2193`）蓋不到「接管確認之後這趟在 checkpoint 之前結束，同一個 instance 裡本艙下一趟（新 SID，可能走另一個呼叫端）再來時修復寫 0 格」的情況（推論），所以記號跟著（本艙, 宇宙）。重啟遺失記號（推論）：重啟之後世界從磁碟載入，修復寫 0 格表示磁碟上已是完整的外殼（協調器之後的轉換只換材料與外觀屬性，6.1.6）；磁碟上不完整時修復一定寫格、照既有規則 checkpoint。 | 只設 `session.uncheckpointed=true`（跨趟的空窗）；把記號寫進 ledger（新欄位、升版）；接管寫入確認之後立刻 checkpoint（修復還沒做，存下的是舊方塊，之後仍要再一次）；只在被接管者全是 PENDING 時才設（規則多一個分支，只省一次 checkpoint）；只在 WRITTEN 時設（v1.2 的寫法：WRITE_FAILED、收斂之後同一個 SID 的重試不會再做接管寫入，沒有記號，v1.2 技術席 T2-I1）。 |
| D-43（fix2） | **生存挖掘的 client／server 一致**：`AttackBlockCallback` 的 client 分支對非創造、非旁觀的玩家攻擊三種方塊一律回 PASS；server 分支在開始挖時依 6.1.7 的定義判斷（不成立回 FAIL 並送提示），`BEFORE` 在挖完時再判一次。三種方塊都走同樣的判斷。controller 的決定（[Ctl-fix2-5]：client 與 server 閘門一致，生存玩家實際挖得動該挖的、挖不動不該挖的）；在開始挖時就由 server 拒絕是起草者的提案，**controller 已採用（2026-12-10）**。新判斷放在既有的非法封包 guard 之後（6.1.7 第 2 點，v1.2 技術席 T2-M2）。 | Fabric 原始碼與 javap（fix2，6.1.7 第 4 點）：client 回非 PASS 會讓生存模式永遠進不了挖掘狀態、永遠挖不動；client 沒有電位與核對狀態，不能照同一個定義判斷，所以 client 一律放行、由 server 判斷。server 在開始挖時就拒絕，玩家立刻看到原因，不必挖到底（鐵鎬約 6 秒）才知道；`BEFORE` 仍要再判，因為挖的期間狀態可能改變。 | client 分支照 block entity 判斷（目前沒有同步，碰巧是 PASS；之後若加同步，生存就挖不動已登記的控制器）；只在挖完時拒絕（玩家挖到底才看到原因）；client 讀 `lamp` 推測可否挖（燈號 0 的 A0r、A2r 也不能挖，推不出來）。 |
| D-44（fix2） | **投影艙與走廊挖不動的提示**：非原版維度裡，非創造玩家開始挖三種方塊時送新的 `m9.mine_refused_projection`「投影艙與走廊的方塊挖不動。」，不送 `m9.mine_refused`。controller 的決定（[Ctl-fix2-3]：不能送「斷電並等旅程結束後才挖得動」，給一句說得通的提示或不送，由起草者定）；選新增 key 是起草者的決定，**controller 已採用（2026-12-10）**。 | v1.1 技術席 T-M4：投影一律挖不動，照「斷電並等旅程結束」做也挖不動，那句會說錯。選新增一句而不是不送：最可能去挖投影外殼的，是困在 Dead Chamber 或封存投影裡的人，沒有任何回饋時會以為是錯誤；字句只陳述事實，不叫玩家做做不到的事。每次開始挖（START）送一則，與 `m9.mine_refused` 相同，不另去重。 | 不送提示（玩家以為壞了）；沿用 `m9.mine_refused`（說錯）；沿用 `maintenance.dismantle_requires_creative`（只講控制器，而且投影的控制器創造模式也拆不了：`ChamberMaintenanceInteraction.resolve` 找不到原艙，推論）。 |
| D-45～D-49（v1.4） | 外殼依位置裝飾、能量柱、走廊：見文末「修訂（2026-12-11，使用者第 37～40 題）」節的 R-15。 | 見 R-15。 | 見 R-15。 |

## 9. 重啟、crash 與恢復窗口

M5§12、M7§10、M8 第 9 節的既有窗口全部保留。下表是 M9 新增或改變的窗口。

| 邊界與持久證據 | 重啟、斷線或 reload 的結果 |
| --- | --- |
| PREPARE 中（未逾時）重啟 | 列仍是 COLLAPSING；開服後依既有的邊緣觸發與閘門重新進入 PREPARE，計時從 0 起算（[D-1]）。HOME 列的等待提示同樣從新的一段起算。 |
| 舊列逾時：終局寫出前 | 同上一列。 |
| 舊列逾時：終局已確認移除，門還沒改 | 列已不在；門若還帶量子膜，供電協調把它交給無主量子膜正規化改成一般開門（M5§10.6 :679）。原艙 latch 若還沒隨 Controller 的 chunk 存下會遺失，比照 M7 v1.6 A 事件 1 的已知 crash 窗口。提示不補送。 |
| 舊列逾時：終局結果不明（QUARANTINED、ROLL_FORWARD_PENDING） | 這個 tick 停止推進；H3 的收斂。收斂成移除：同一個 instance 補設 latch（[D-29]），門照無主量子膜正規化；重啟之後才收斂成移除則不設 latch（第 14 節）。收斂回 COLLAPSING 時同第一列。 |
| 一般門列逾時：CLOSE 寫出前 | 同第一列。 |
| 一般門列逾時：CLOSE 已 checked，到門、checkpoint、收據、移除之間 | 沿 M7§5.3、§10 與 M8 V16 的一般門列 CLOSE 縫隙：HomeClosure 依 DoorGoal（OPEN）冪等收尾。提示不補送。 |
| 一般門列逾時：CLOSE 寫出結果不明 | 這個 tick 停止推進；沿 M7 的 roll-forward 與 `reconcilePending`（M8§7.4 情況二）；確認之後收尾，提示在同一個 instance 內補送一次（2.3）。 |
| 接管寫入：寫出前被拒（閘門未確認） | ledger 不變；CONFIRMING 等待，下一個 tick 再判斷。 |
| 接管寫入：WRITE_FAILED（roll-forward，結果不明） | 本艙這趟 SEALED(`PROJECTION_FAILED`)（可重試），比照既有 PENDING 寫入失敗；索引不動；「接管後還沒 checkpoint」的記號照樣設（[D-42]，v1.2 技術席 T2-I1）。`CollapseAuthorities` 依既有的收斂與退避重寫：(1) 收斂確認後，磁碟是接管後的內容；本艙依 §11.2 的邊緣觸發重試時，第 0 步 site 對齊把索引改成本艙的 COMPLETE，第 1 步已沒有其他艙的紀錄，`known` 是 FOUND，走修復，不會 `PROJECTION_CONFLICT`（[D-25]、V14 (5)）；這次重試不會再做接管寫入，修復寫 0 格時靠 WRITE_FAILED 當時設的記號 checkpoint 才 READY。(2) 收斂之前重啟：記號遺失；磁碟是舊版或新版，開服由磁碟建索引（SUPERSEDED 不入索引），兩種都一致；舊版時本艙重試會再接管一次（再設記號），新版時照 [D-42] 的重啟理由。(3) 收斂之前、重試之前：索引仍是舊艙的 COMPLETE，那座外殼照舊受保護、顯示 Dead Chamber（第 14 節）。 |
| 接管寫入已確認（或 WRITE_FAILED 之後已收斂），修復與 checkpoint 之前（同一個 instance） | 「接管後還沒 checkpoint」的記號在（[D-42]）：本艙這趟或之後任何一趟到這裡，修復寫 0 格也先 checkpoint 才 READY。這趟若在此之前結束，接管照樣成立（4.4 最後一點）。 |
| 接管寫入已確認，修復與 checkpoint 之前，當機或停服 | 記號遺失（不持久化）。開服時以 schema 2 建索引（SUPERSEDED 不入索引，本艙的 COMPLETE 受保護）；本艙的列仍是 COLLAPSING，重新進 PREPARE 後走修復（`ALREADY_COMPLETE`）。磁碟上的外殼不完整（例如被接管者第一次寫入的方塊沒存下）時修復一定寫格、checkpoint 才 READY；磁碟上已完整時修復可能寫 0 格、不 checkpoint，這時存下的就是有效的外殼（[D-42] 的理由，推論）。V17 原生鏈（phase 1 以 halt 結束、不存檔）。 |
| 接管之後，舊艙的永久封存列在開服時 | 不對那座外殼做任何門的動作（4.5）；開服提醒是 INFO（4.7）。 |
| 拼板或燈號寫入之後、chunk 存檔之前 | 回到寫入之前的方塊狀態；下一次刷新、開關門或修復再補寫（外觀，不影響玩法）。 |
| 出發被拒的提示紀錄、等待提示的時間 | 只在記憶體；重啟後第一次被拒立即提示，等待提示從新的 PREPARE 段起算。 |
| `/reload` | 不影響逾時計時與接管（兩者都不讀 datapack 設定）；`/reload` 進行中的出發被拒依 3.2 提示（DATA_UNAVAILABLE）。 |
| 原艙外殼轉換寫到一半、chunk 存檔之前 | 外殼一半基岩一半合金（或回到全基岩）；結構判定接受兩種，艙照常有效；下一次協調（presence NONE 時）補完（6.1.5）。不寫權威檔，不需要 checkpoint。 |
| 投影外殼在修復中轉換、checkpoint 之後被協調器轉完剩下的格、當機 | 投影回到 checkpoint 時的狀態（含基岩），仍有效；下一次載入或造訪再轉（6.1.6）。M5「READY 時投影已 checkpoint」不受影響（研究稿二 6.2）。 |
| 生存拆除控制器（`dismantleOrigin` 成功、掉落之後、chunk 存檔之前） | 沿既有的拆除窗口（創造模式拆除相同的 registry 移除與世界寫入）；掉落物是實體，與世界一起存。重啟之後若 Controller 還在而 registry 已移除，照既有的 `mutateController`／協調規則處理（推論，與創造模式拆除相同）。 |
| 開服或區塊載入後、第一次協調之前 | `reconciledOffOrigins` 不持久化（`ChamberProtectionService.java:30-31`）：OFF 的原艙在第一次協調之前生存挖不動（約 1 秒），送 `m9.mine_refused`（6.1.7）。 |
| 一般門列的投影 ledger 由未確認轉為已確認（`convergeProjection`），被接管的舊艙還有以那個宇宙為目的地的列 | 舊艙的列讀到 SUPERSEDED：略過，不寫、不登記（7.1、[D-30]）。本艙的一般門列在收斂時登記本艙的 COMPLETE：在本艙下一次準備做 site 對齊之前，同一位置的索引可能有舊、新兩筆，`uniqueSite` 回空，那座投影顯示未核實（燈號 0）（v1.1 技術席 T-M1；第 14 節）。 |

## 10. 提示與比較器

- 比較器：不變（M7§6、M8 第 10 節、`ChamberStatusSignal`）。燈號是比較器的外觀對照，只多分出 Dead Chamber（5.3、1.5.1）。逾時取消之後，出發艙 latch 為真，比較器是 3（M7 v1.6 A）。
- 各狀態下玩家看到的燈號、比較器與提示的總表在 1.5；本節只列 M9 新增的提示。
- 新的提示一覽（actionbar；zh_tw 與 en_us 同 key，字句由起草者撰寫，[D-24]；「」內原句取自選項說明的標 ★）：

| 時機 | key | zh_tw | en_us |
| --- | --- | --- | --- |
| 準備逾時取消（舊列：在線參與者；一般門列：未跨越的在線參與者） | `message.quantumchamber.m9.prepare_timed_out` | 目的地準備逾時，這趟已取消★ | Destination preparation timed out; this trip has been cancelled. |
| 等待：載入 | `message.quantumchamber.m9.prepare_wait.loading` | 正在載入目的地，請稍候；關門可以取消這趟。 | Loading the destination, please wait. Close the door to cancel this trip. |
| 等待：有人 | `message.quantumchamber.m9.prepare_wait.occupied` | 目的地的艙位有人，等他離開後繼續；關門可以取消這趟。 | Someone is in the way at the destination chamber; waiting for them to move. Close the door to cancel this trip. |
| 等待：確認資料（舊列、一般門列、HOME 列） | `message.quantumchamber.m9.prepare_wait.confirming` | 正在確認旅行資料，請稍候；關門可以取消這趟。 | Confirming travel data, please wait. Close the door to cancel this trip. |
| 等待：艙體被改動 | `message.quantumchamber.m9.prepare_wait.unstable` | 目的地的艙體一直被改動，等它穩定後繼續；關門可以取消這趟。 | The destination chamber keeps being changed; waiting for it to settle. Close the door to cancel this trip. |
| 等待：接管 | `message.quantumchamber.m9.prepare_wait.takeover` | 目的地的舊艙體還有旅程在進行，等它結束後繼續；關門可以取消這趟。 | The old chamber at the destination still has a trip in progress; waiting for it to finish. Close the door to cancel this trip. |
| 等待：確認原艙（HOME 列） | `message.quantumchamber.m9.home_wait.root` | 正在確認原艙能不能回，請稍候；關門可以取消這趟。 | Checking whether the home chamber can be reached, please wait. Close the door to cancel this trip. |
| 出發被拒：參與者忙 | `message.quantumchamber.m9.start_rejected.participant_busy` | 有參與者還在另一趟旅程中★ | A participant is still on another trip. |
| 出發被拒：平台 | `message.quantumchamber.m9.start_rejected.platform_unsupported` | 存檔所在的磁碟不支援量子旅行（需要 Windows 本機 NTFS），不能出發。 | This save's drive does not support quantum travel (a local Windows NTFS drive is required). |
| 出發被拒：資料 | `message.quantumchamber.m9.start_rejected.data_unavailable` | 旅行資料暫時無法讀取（例如正在重新載入設定），請稍後再試。 | Travel data is temporarily unavailable (for example, settings are reloading). Try again later. |
| 出發被拒：走廊 | `message.quantumchamber.m9.start_rejected.corridor_full` | 走廊容量已滿，稍後再試★ | The corridor is full. Try again later. |
| 出發被拒：紀錄 | `message.quantumchamber.m9.start_rejected.journal_unavailable` | 旅程紀錄暫時寫不進去，請稍後再試。 | The trip record cannot be written right now. Try again later. |
| 放置被拒（平行宇宙或走廊裡放合金、艙門、控制器） | `message.quantumchamber.m9.place_refused` | 量子艙的方塊只能放在主世界、地獄或終界。 | Quantum chamber blocks can only be placed in the Overworld, the Nether or the End. |
| 生存挖掘被拒（原版維度裡開始挖或挖完合金、艙門、控制器而條件不成立，6.1.7 閘門 2、3） | `message.quantumchamber.m9.mine_refused` | 這座艙還有電、正在使用中，或還在核對狀態；斷電並等旅程結束後才挖得動。 | This chamber is powered, in use, or still being checked. Cut the power and wait for any trip to finish before mining it. |
| 生存挖掘被拒（平行宇宙或走廊裡開始挖合金、艙門、控制器，6.1.7 閘門 2） | `message.quantumchamber.m9.mine_refused_projection` | 投影艙與走廊的方塊挖不動。 | Projection chamber and corridor blocks cannot be mined. |

- 共 15 則：逾時 1、舊列與一般門列的等待 5（其中 CONFIRMING 也用在 HOME 列）、HOME 列專用的等待 1、被拒 5、放置被拒 1（[D-37]）、生存挖掘被拒 2（[D-40]、[D-44]）。
- 創造模式拆除的既有字句（`maintenance.*`）不變。
- 新的方塊名稱 `block.quantumchamber.adaptive_alloy`：zh_tw「自適應合金」、en_us「Adaptive Alloy」（6.1.2）。
- 每一則都是 translatable，不帶參數、UUID 或 schema（M7§11）。兩份 lang 同 key；既有的 `M7HomeFeedbackTest` 只守 m7、m8、maintenance 的前綴（`src/test/java/dev/quantumchamber/chamber/M7HomeFeedbackTest.java:31`），m9 由 V08 守（技術席 M-10）。
- 送出時機、對象、去重與重送：逾時見 2.3；等待見 2.5；被拒見 3.3（含經 Controller 關門，[D-27]）。
- 補充 M8 第 10 節提示表（:657-671）：在表中補上上列 15 則；表的其餘列不變（規格席 M-14：只有增列，統一用「補充」）。

## 11. 驗收

平台：依 [R①]，只以 Windows 驗收；JUnit 兩平台都跑，Ubuntu 不採計。GameTest 欄標明放在哪個類別與段（[D-23]）：「M5 段」＝M5 GameTest run；「default」＝default GameTest run；M7 各段名沿 `scripts/verification/m7-inventory.json`。外殼合金與生存取得的驗收見 V24～V32、H08；外殼裝飾、能量柱與走廊見 V33、V34、H05、H09（文末修訂 R-10）。

### 11.1 自動驗收（每列至少一項精確斷言）

| ID | 平台／位置 | 斷言 |
| --- | --- | --- |
| V01 | JUnit | 逾時純函式：`PREPARE_TIMEOUT_TICKS`＝6000；`now−since`＝5999 時不逾時、6000 時逾時；`since<0` 不逾時；HOME 列在任何 `now−since` 都不逾時（[Q24]）。等待提示：段開始後 199 不送、200 送；上一則後 199 不送、200 送；時點（段開始起每 200 ticks）落在不擁有門的期間時跳過、不補送，下一個時點照常送（2.5）。600 ticks WARN 的 `waitWarning`（`CollapseService.java:517-519`）不變。testmod 縮短上限的接點不出現在 release JAR（沿既有 artifact oracle）。 |
| V02 | JUnit | journal：`CloseReason` 的值依序恰為 M8 的 9 個加 `PREPARE_TIMEOUT`；`Seal`、`ExploreSeal` 值集合不變。`PREPARE_TIMEOUT` 的 CLOSE：exact keys 編解碼往返相同；單 SID 收據（`HomeReceiptStore`）含 `PREPARE_TIMEOUT` 的編解碼往返相同、exact keys 照舊（規格席 M-11）；下列都拒絕：M7 列（含 HOME 列）、SOURCE 列、PASSAGE_READY、SEALED、`DoorGoal`＝CLOSE_IF_CLEAR_ELSE_OPEN、`ObservedAt`＜Committed、`ClosedAt`＜`ObservedAt`、Evidence 多或少鍵、Evidence Kind 與原因不符。`HomeClosure` 的純決策：`decide` 在任何事實下都不產生 `PREPARE_TIMEOUT`（既有 `generalRowNeverRootStop` 的「沒有事件時只有這三種」照舊）；`prepareTimeout(row, observedAt, now)` 只對合格列、`observedAt==now` 回 Close，對 HOME 列一律不回。 |
| V03 | JUnit | 預算：M7 列的 `shapes` 不含 `PREPARE_TIMEOUT`；一般門 UNIVERSE 列含一個 COLLAPSING＋`PREPARE_TIMEOUT` 形狀，SOURCE 列不含；所有形狀都能建構；`requireReserved` 對含 M7 列、一般門列（各種狀態，含 SEALED 每一種 `ExploreSeal`）的 journal 除 `CapacityExceeded` 外不丟例外；接近 16 MiB 時 `PREPARE_TIMEOUT` 的 CLOSE 在預留之內一定寫得進。M8 V19 的耗時上限照舊。 |
| V04 | GT（M5 段：`M5UniversePassageGameTests`） | 舊列逾時：以 testmod 擋住準備（例如 entity storage 或寫入 hold）並縮短上限。到期的 tick：列 checked 移除（current、flushed 都沒有）；原艙 25 格門 `open=true`、`membrane=none`；原艙 latch 為真；每位在線參與者恰收到 `m9.prepare_timed_out` 一則；「PREPARE 逾時」WARN 恰一則；目的宇宙的 catalog 與 discovery 保留；目的世界的票已釋放。之後：只斷電再供電不出發（比較器 3，燈號 1）；參與者親手關門 → 下一次刷新以新 SID 出發。 |
| V05 | GT（ExploreDoor 段：`M7ExploreDoorGameTests`） | 一般門列逾時：同樣擋住、縮短。到期：checked CLOSE，`CloseReason`＝`PREPARE_TIMEOUT`、`DoorGoal`＝OPEN、Evidence 的 ObservedAt＝ClosedAt＝當下 game time；之後單 SID 收據 exact、列移除；B 門 25 格一般開門；B latch 為真；未跨越的在線參與者各恰一則 `m9.prepare_timed_out`；A 的方塊（快照依第 13 節忽略 `lamp`、`panel` 與合金的 `deco`、`facing`）與容器不變（v1.1 技術席 T-M5）。之後：只斷電再供電不出發（B 比較器 3）；參與者親手關門 → 下一次刷新以新 SID 出發（規格席 M-6）。 |
| V06 | GT（M5 段與 ExploreDoor 段各一） | (1) 取消寫不出去：以 journal 寫出故障注入讓取消回 RESTORED，到期後不送逾時提示、門仍由 PREPARE 擁有（參與者關門仍會取消）、準備照常推進；固定 N ticks 內取消的嘗試次數不超過依 200→12000 退避算出的上限；解除故障後下一次嘗試成立，提示恰一則。(2) 同一 tick 參與者關門與到期：恰一個終局，提示只對應成立的那一個。參與者先：參與者關門的終局，舊列門是關門。逾時先（2026-12-11 使用者裁示「照現行程式，改驗收字句（建議）」，原文見 M9 note）：只有逾時一個終局；那一刻門是一般開門、latch 為真；玩家那一下是一般的關門，門關上、latch 清除、條件成立就以新 SID 出發（[Q9]「要再出發得親手重新關門」的那一下）。(3) 到期前斷電：退回 WAITING；恢復供電後原參與者走出再走進，新的一段從 0 起算（在舊上限的剩餘時間過後仍未逾時）。(4) 取消寫出結果不明（注入 ROLL_FORWARD_PENDING）：那個 tick 不改門、不提交 READY（技術席 M-5）。(5) 舊列取消收斂成移除（同一 instance）：原艙 latch 為真（[D-29]）。 |
| V07 | GT（M5 段與 ExploreDoor 段；HOME 列在 Passage 段：`M7HomePassageGameTests`） | 等待提示：擋在各類別時，段開始後第 200 tick 艙內參與者各收到該類別的 key 恰一則，第 400 tick 再一則；艙外的參與者沒有；提交 PASSAGE_READY 之後不再送；舊列 `readyPaused` 期間與一般門列、HOME 列 `PAUSED` 期間不送。舊列與一般門列涵蓋 LOADING（entity storage hold）、OCCUPIED（重做時範圍內有非旁觀玩家）、CONFIRMING（投影 ledger 未確認的寫入）、UNSTABLE（以既有的再驗修復 fixture 讓不變量 cell 每 tick 被改動；plan 找不到可重複的 fixture 時改以 V08 的 JUnit 涵蓋並在 plan 寫明理由，規格席 M-5）、TAKEOVER（V14 的情境）。HOME 列涵蓋 ROOT（A 準備票 hold，與 A 的核對 UNKNOWN）與 CONFIRMING（B 的投影 ledger 未確認），而且 PREPARE 超過 6000 ticks 仍不取消、列仍在、門仍是量子膜（[Q24]）；參與者關門照舊 `PARTICIPANT_CLOSED`。 |
| V08 | JUnit | 等待類別：`DestinationPreparer` 每個 `Step.Waiting`／`Readiness.Waiting` 的產生點都帶 2.5 表中的類別（逐點）；4.2 的接管判定把 TAKEOVER 與 CONFIRMING 分開；HOME 列的分類純函式（2.5）；類別 → key 的對照；兩份 lang 都有第 10 節全部 15 個 key 與 `block.quantumchamber.adaptive_alloy`、非空白，而且 zh_tw 逐字等於第 10 節（含三句 ★）。`M7HomeFeedbackTest` 的前綴清單加 `message.quantumchamber.m9.`（第 13 節），或新增同等的測試。 |
| V09 | GT（原艙：default 的 `M2CorridorGameTests`；投影艙：Entry 段的 `M7ExploreDepartureGameTests`） | 出發被拒：五類各自造出（PARTICIPANT_BUSY：艙內一位玩家仍被另一座艙的 session 佔用，例如那趟選門之後、同伴還沒返還的 MEASURED（M5§5 的 `occupies`）；PLATFORM_UNSUPPORTED：`CheckpointPlatformFault`；DATA_UNAVAILABLE：`/reload` hold 或 discovery 讀不到；CORRIDOR_FULL：容量 fixture；JOURNAL_UNAVAILABLE：寫出故障）。第一次被拒的刷新，艙內參與者各恰一則對應 key；之後 199 ticks 內的刷新不再送，第 200 tick 之後的刷新再送；類別改變時下一次刷新立即送；解除原因後出發成功，紀錄清除。比較器始終 7（燈號 2）。**經 Controller 關門**（[D-27]，3.3）：分兩案，與上面「第一次被拒的刷新」的情境分開造：(a) 點 Controller 的人是艙內參與者：那個 tick 他恰收到一則對應的 m9 key（由協調器送，`onUse` 不再送），沒有收到「條件已齊，等待啟動。」；(b) 點 Controller 的人在艙外（不是參與者）：他恰收到一則對應的 m9 key（由 `onUse` 送），艙內參與者照上面的規則各恰一則（v1.1 技術席 T-M5）。**只讀**（規格席 M-4）：同一情境以 testmod 開關關掉提示的送出，`start` 的回傳、journal、registry、暫占與走廊的結果和開著時逐項相同。 |
| V10 | JUnit | 被拒原因：`StartRejection` → key 的對照；去重純函式（無紀錄、同類別 199／200、不同類別、清除）；`consumeStartRejection` 讀一次就清；同一 tick 的被拒類別查詢（[D-27]）：同 tick 回類別與這個 tick 已送出的對象、下一 tick 回空；點擊者在已送出的對象之內時 `onUse` 不再送，不在之內時送一則（3.3）。 |
| V11 | JUnit | ledger schema 2：exact keys 依 Status；`SchemaVersion=1` 含 SUPERSEDED、`SchemaVersion=2` 不含 SUPERSEDED、`SupersededBy` 等於自己、`SupersededBy` 在同宇宙同位置沒有紀錄、SUPERSEDED 少或多 `SupersededBy` 都拒絕；schema 1 的 M8 檔照舊讀；寫出的版本依內容（沒有 SUPERSEDED 時位元組與 M8 相同）；接管寫入的合法與不合法轉換（PENDING／COMPLETE→SUPERSEDED；本艙新 key 直接 COMPLETE 只在接管寫入中；本艙 PENDING 在接管寫入中前進為 COMPLETE；一般寫入的新 key 直接 COMPLETE 丟 `IllegalArgumentException`）；`writeProjection` 對 SUPERSEDED 的 key 與「新 key 落在其他艙占用的位置」回 `CORRUPT`，不丟例外（[D-30]）。 |
| V12 | JUnit | 保護索引：SUPERSEDED 不在 `protects`、`intersecting`、`uniqueSite`、`projectionController`；`reconcileSite` 之後同一位置的 `uniqueSite` 回本艙、`protects` 對外殼格仍為真（無縫）；`reconcileSite` 冪等（已一致時不建立新 snapshot）；只改同一位置，其他位置的紀錄不變；索引落後 ledger（索引仍有被接管者的 COMPLETE、沒有本艙）時 `reconcileSite` 之後一致；開服 `load` 以含 SUPERSEDED 的清單建立，結果同上。 |
| V13 | GT（M5 段：`M5UniverseProjectionGameTests`） | 舊列接管（被接管者 COMPLETE、Controller 在）：艙 X 去宇宙 U（COMPLETE）；U 的外殼 interior 放一個裝了物品的箱子，一位非旁觀玩家站在 interior；拆除 X（registry 移除）；在同一位置、同一朝向重建 Y 並供電（新 UUID）；Y 出發選 EXISTING U。斷言：沒有 SEALED；ledger 的 `(X,U)` 是 SUPERSEDED、`SupersededBy`＝Y，`(Y,U)` 是 COMPLETE、位置相同；`uniqueSite` 回 `(Y,U)`；箱子內容逐項相同；站在 interior 的玩家全程活著、位置不變；沒有呼叫 `ProjectionArrival`；修復寫入的格數等於與目標不同的不變量 cell 數，之後 checkpoint、READY；跨越者收到 `m5.arrived_existing`；U 的 Controller 燈號不再是 Dead。對照組：位置偏 3 格（只相交）時照舊 `PROJECTION_CONFLICT`（沿既有 `prepare_seals_a_conflict_when_another_chamber_completed_an_overlapping_projection`）。 |
| V14 | GT（M5 段） | 接管判定：(1) X 已拆除、只剩已確認的永久封存列（EXISTING_INELIGIBLE fixture）→ 可接管；(2) X 已拆除，但以 fixture 留一筆 X 的非永久列 → Y 的 PREPARE 停在 TAKEOVER 等待、不封存、不寫 ledger，艙內參與者收到 `prepare_wait.takeover`；移除那筆列之後下一個 tick 接管；(3) 同 (2) 但不移除，到期 → 逾時取消（V04 的斷言）；(4) registry 不健康（注入 loadError）→ 等待、不封存，艙內參與者收到的是 `prepare_wait.confirming`（不是 takeover，規格席 M-3）；(5) 接管寫入 WRITE_FAILED（注入投影 ledger 的寫出故障）：Y 這趟 SEALED(`PROJECTION_FAILED`)；解除故障、ledger 收斂之後，Y 依邊緣觸發重試：不得 `PROJECTION_CONFLICT`，`uniqueSite` 回 `(Y,U)`，走修復到 READY（技術席 C-1）。另一案用 V23 (4) 的前置（X 是 M9 build 的 PENDING、方塊已等於 Y 的目標，以 testmod 接點暫停協調器對 U 的外觀維護寫入）：同樣讓接管寫入 WRITE_FAILED、解除故障、收斂、重試，**重試時修復寫 0 格，READY 之前仍 checkpoint 恰一次**（以 `installChunkCheckpointProbe` 計數；[D-42]，v1.2 技術席 T2-I1）。JUnit 另驗三態純函式，含「舊 UUID 仍登記 → 衝突」。 |
| V15 | GT（EntryTrip 段：`M7HomeEntryTripGameTests`；ExploreTrip 段：`M7ExploreTripGameTests`） | (1) 困在舊外殼的人回家：V13 之後，Y 的那趟收尾；原本站在 U 外殼裡的玩家（有 QuantumState）在 U 親手關門出發 → 走廊有 HOME 門 → 點 HOME → 回到 Y 的原艙同座標，`home_arrived`。(2) 從投影艙經一般門接管：Y 從另一座投影艙 B 經一般門抽到 U（EXISTING）→ 同 V13 的接管斷言。 |
| V16 | GT（Corridor 段：`M7SealReleaseGameTests`） | 舊列的門權威：X 有一筆以 U 外殼為 Entry 的永久封存 HOME 列；Y 接管 U 之後，Y 從 U 出發的旅程在 PREPARE 時，參與者關 U 門 → Y 的 `PARTICIPANT_CLOSED`（不是一般開關）；以開服集合 fixture 模擬重啟，X 的列不改 U 的門（門仍是 Y 的膜）；`exploreTrip` 只看 Y 的列；接管之後 U 的 presence 以 Y 的列判斷（X 的永久封存列不再讓它是 COLLAPSE）。開服提醒：X 已拆除的永久封存列，模擬重啟後是 INFO 一則、字句含「原艙已拆除」，沒有 ERROR；X 仍登記（停用、未拆）時照舊 ERROR 一則，字句含「解除佔地：」「封存紀錄保留在 journal」「同一位置、同一朝向」與「接管」（規格席 M-15）。 |
| V17 | Windows 原生（M5 collapse 鏈，新增一條，名稱由 plan 定，不含數字） | 接管之後重啟：phase 1 讓 Y 的旅程完成接管寫入（checked，已確認）、在修復的 checkpoint 之前以 halt 結束（不存檔，比照既有原生鏈的 halt 結束；模擬當機）；phase 2 開服：ledger 是 schema 2、`(X,U)` SUPERSEDED、`(Y,U)` COMPLETE；保護索引建立時 SUPERSEDED 不入索引、U 外殼格受保護；Y 的列繼續 PREPARE 到 READY；READY 時 U 的外殼逐格等於文末修訂 R-3 的表、門格 `panel` 等於公式、Controller 在；沒有 SEALED、沒有 ERROR。phase 2 不斷言修復寫入的格數與 checkpoint 次數：開服後協調器的投影分支可能先補好外殼，修復就寫 0 格、不 checkpoint，兩者都合規（[D-42] 的重啟理由，v1.1 技術席 T-M3）；接管後必定 checkpoint 由 V23 (4)、(5) 在同一個 instance 內驗。 |
| V18 | JUnit | 方塊狀態與資源：bulkhead 520 個、Controller 24 個、合金 40 個（`deco`、`facing`；對應、模型與舊 NBT（含帶 `strip` 的 NBT）照文末修訂 R-10 的 V18）；預設 `panel=0`、`lamp=0`；沒有新屬性的舊 NBT 經 `NbtHelper.toBlockState` 與 `BlockState.CODEC` 兩條路徑都解成預設值；每個狀態的光照逐一等於 5.4 的表；兩個 blockstate JSON 每個狀態恰對到一個 variant，對到 5.5 規定的模型，模型與材質檔都存在、材質是 16×16；拼板公式：四個朝向，每格 (x,y) 的 `panel` 與 5.2 的公式相同、25 格兩兩不同，同一面門從南／西看與從北／東看的 tile 順序互為鏡像；`withPanel` 以外的程式碼不寫 `PANEL`，`LAMP` 只在燈號寫入點寫（守門，比照 `everyOpenAndMembraneWriteGoesThroughTheBulkheadGuards`）。合金的 blockstate（隨機 variant）、模型、item 模型與材質都存在；三個掉落表、三個配方、三個配方書進度與四個 tag 檔的 JSON 可解析，內容等於 6.1.4。 |
| V19 | GT（default：`M1ChamberGameTests`；M5 段：`M5UniverseProjectionGameTests`） | 拼板時機：未登記、結構完整的艙，玩家開關整面門之後 25 格 `panel` 等於公式；已登記的艙（從 `panel=0` 的舊狀態開始）在下一次協調後等於公式；投影第一次寫入後等於公式；M8 時期的投影（`panel=0`）：以 testmod 接點暫停協調器對投影的外觀維護寫入（外殼轉換（含合金的 `deco`、`facing`）、`panel`；燈號照寫；接點只在 testmod，做法比照 `M5TestHooks` 的 mixin，由 plan 定）時，下一次修復寫入 25 格並 checkpoint 恰一次（以既有的 `M5GameTestSupport.installChunkCheckpointProbe` 計數，`src/testmod/java/dev/quantumchamber/gametest/M5GameTestSupport.java:178`），之後再修復寫 0 格；不暫停時只斷言修復之後 25 格 `panel` 等於公式（協調器或寫入器誰先補都合規，v1.1 技術席 T-M3）。燈號改變之後，投影的修復與 checkpoint 後再驗都寫 0 格（不會一直改寫）。走廊門、走廊入口艙（含玩家點它的門之後）的 `panel` 恆為 0（技術席 M-4）。原艙 A 的 `panel` 與 `lamp` 的值以具名斷言核對（第 13 節的快照忽略它們）。 |
| V20 | GT（default：`M1ChamberGameTests`；Entry 段：`M7HomeEntryGameTests`） | 燈號：原艙依序沒電→待機→就緒→旅程中→通道開，燈號依 5.3 的表、比較器值不變；投影艙在原艙拆除後 lamp＝5，未核實（索引退化）時 lamp＝0；永久封存仍佔住的投影艙 lamp＝3；燈號改變前後 block entity 是同一個物件、`ChamberState` 與 NBT 不變。旗標：Controller 旁放一個面向它的 observer，燈號經歷 5 次改變，observer 輸出脈衝 0 次；相鄰紅石線的強度不變。原艙在燈號改變的那一次協調中，`completeReconciliation` 照樣完成（斷電停用後仍能解除保護到 OFF）。提早 return 的分支（例如 Controller 的 cachedState 不一致）不寫燈號。 |
| V21 | JUnit | 燈號對照純函式：(`ChamberState`, 是否 Dead) → lamp，逐一列舉；只有 INVALID＋Dead 才是 5；與 1.5.1、5.3 的表、`ChamberStatusSignal` 的比較器值一一對照。 |
| V22 | Windows（既有全部 gate） | 回歸：既有案例依第 13 節處置後全部通過；M8 V20 的範圍照舊；`FamilyCapabilityVersion` 仍為 0。 |
| V23 | GT（M5 段：`M5UniverseProjectionGameTests`） | 接管的其他子情境（[Ctl-fix1-2]，規格席 I-3）：(1) X 只有 PENDING、U 的 Controller 在（以 fixture 讓 X 的第一次寫入完成、COMPLETE 寫入之前中止，再拆 X）：接管寫入之後 `(X,U)` SUPERSEDED、`(Y,U)` COMPLETE；interior 的箱子內容與站在 interior 的玩家不變；沒有呼叫 `ProjectionArrival`；走修復到 READY。(2) X 只有 PENDING、U 的 Controller 不在（以 fixture 讓 X 寫 PENDING 之後、第一次寫入之前中止）：U 的 interior 先放一格石頭與一個裝了物品的箱子、一位非旁觀玩家站在 interior、一位站在一格外殼目標格上；接管寫入之後 ledger 同 (1)；修復先 OCCUPIED 等待（站在外殼格上的人），他離開之後寫外殼、Controller 與門；interior 的石頭與箱子內容不變；兩位玩家都活著；沒有呼叫 `ProjectionArrival`、沒有 `death.attack.quantumchamber.projection`。(3) Y 已有 PENDING、X 有 COMPLETE：同一筆接管寫入中 `(Y,U)` 前進為 COMPLETE，走修復。(1)～(3) 都以 checkpoint 探針（`M5GameTestSupport.installChunkCheckpointProbe`）斷言 READY 之前 U 至少有一次 checkpoint。(4) **修復寫 0 格仍 checkpoint**（[D-42]，v1.1 技術席 T-I1）：X 只有 PENDING、U 的 Controller 在，而 X 第一次寫入的方塊已等於 Y 的目標（M9 build 寫的合金、裝飾與 `panel`；以 testmod 接點暫停協調器對 U 的外觀維護寫入，讓結果確定）：接管寫入確認之後 Y 的修復寫 0 格，READY 之前 checkpoint 恰一次，之後「接管後還沒 checkpoint」的記號已清除。(5) **跨趟**：同 (4) 的前置，接管寫入確認之後、checkpoint 之前由參與者關門結束這一趟；同一個 instance 裡 Y 的下一趟（新 SID）再抽到 U：修復寫 0 格，READY 之前仍 checkpoint 恰一次；再下一趟（記號已清除）修復寫 0 格時不 checkpoint（既有捷徑照舊）。 |
| V24 | JUnit | 結構判定（[D-32]）：外殼 192 格全基岩、全合金、任意混合都有效；合金不論 `deco`、`facing` 都有效；任何一格是其他方塊（含空氣、石頭）都是 SHELL_MISSING；`WorldChamberBlockView.cellAt` 對 40 個合金狀態都回 `ChamberCell.BEDROCK`；門板與 Controller 位置的判定不變。裝飾表：照文末修訂 R-10 的 V24（[D-46]）。 |
| V25 | GT（default：`M1ChamberGameTests`） | 原艙外殼轉換（[D-33]、[D-45]、[D-46]）：以基岩蓋、供電登記 → 登記的同一次刷新外殼 192 格逐格等於文末修訂 R-3 的表，門、Controller、interior 不變，INFO 恰一則；以一般合金蓋的艙登記之後 58 個裝飾格寫好（INFO 記寫入 58 格）；半基岩半合金的已登記艙有效，下一次刷新補完（`facing` 被改掉的裝飾格一併補回）；旅程中（presence ACTIVE、COLLAPSE、BUSY）不轉、裝飾也不補；永久封存而還沒解除時不轉，包括 registry 留著旅程開始之前的 OFF、而 A 仍啟用或有電的情況（以 fixture 讓 A 斷電核對到 OFF、chunk 卸載，再讓一筆以 A 為原艙的一般門列進入永久封存，之後載入 A：外殼不變，A 停在 A8；v1.2 技術席 T2-M1）；依 M7 v1.6 D 解除（停用、實際斷電）的那一次協調就把外殼轉成合金（同一次刷新 power state 變成 OFF）、HOME 核對與 Dead Chamber 判定的結果不變（[Ctl-fix1-20]），舊列的封存（presence COLLAPSE）與 HOME 列的封存（presence BUSY）各一案（v1.1 技術席 T-M2，[Ctl-fix2-2]）；解除之後重新供電或啟用（回到 A8）時不轉；未登記的不轉；結構不完整的不轉、不補；貼著外殼的 observer 在轉換時輸出 0 次脈衝。 |
| V26 | GT（M5 段：`M5UniverseProjectionGameTests`） | 投影外殼（[D-34]、[D-45]、[D-46]）：第一次寫入的外殼逐格等於文末修訂 R-3 的表；以 fixture 造的舊基岩投影在 EXISTING 造訪時：以 V19 的 testmod 接點暫停協調器對投影的外觀維護寫入，修復寫入 192＋25 格並 checkpoint 恰一次、之後再修復寫 0 格；不暫停時只斷言 READY 時外殼逐格等於表、`panel` 等於公式，寫入格數與 checkpoint 次數依先轉的是協調器或寫入器而定（checkpoint 0 或 1 次都合規，v1.1 技術席 T-M3）；裝飾格被改成一般合金或 `facing` 被改掉時下一次修復補回；T5 時期的投影（192 格都是一般合金）在暫停協調器時修復恰寫 58 格、checkpoint 恰一次，之後再修復寫 0 格；協調器把已載入、已核實與 Dead Chamber 的 COMPLETE 投影外殼轉成合金（燈號、比較器不變）；PENDING 與索引退化時不轉；接管（V13）之後 U 的外殼是合金。 |
| V27 | GT（default：`M1ChamberGameTests`） | 生存挖掘（[D-36]，以 fake 生存玩家、鐵鎬）：未登記的艙的合金、艙門、控制器掉回方塊；已登記 POWERED → 取消、不扣耐久、不掉落、送 `m9.mine_refused`；OFF 但這個 instance 還沒協調過 → 同上；OFF、已協調、Controller 有紅石輸入 → 同上；OFF、已協調、閒置 → 外殼與艙門掉回方塊（裝飾格掉的是一般合金，放下是 `deco=0`、`facing=north`），registry 紀錄保留、結構不完整；同艙另一端有旅程、本艙已斷電 → 取消並送 `m9.mine_refused`；挖控制器 → `dismantleOrigin` 成功、registry 移除、控制器物品掉落而且沒有 block entity 資料、這座艙的投影 lamp＝5（Dead）；同艙另一端有旅程（暫占）時挖控制器被拒、registry 不變；石鎬不掉落（`needs_iron_tool`）；創造模式的拆除照舊。各「被拒」的情況，開始挖（server 的 `AttackBlockCallback`）就回 FAIL 並送 `m9.mine_refused`，挖完（`BEFORE`）也拒絕；開始挖時條件成立、挖的期間重新供電時，挖完被 `BEFORE` 拒絕、送 `m9.mine_refused`、不掉落（6.1.7 閘門 2、3，[D-43]）。**A0r**（v1.1 規格席 S-I1）：OFF、已協調時挖掉一格外殼之後，重新供電：燈號 0、比較器 0，挖其他格被拒並送 `m9.mine_refused`，補回缺的格被保護擋下（方塊沒放上）；斷電、核對到 OFF 之後補得上，結構恢復完整，下一次協調外殼仍是合金。**永久封存解除之後**（A9，v1.1 規格席 S-M5）：舊列永久封存（EXISTING_INELIGIBLE fixture）、已停用、已斷電、OFF、已協調：生存挖外殼掉回方塊；挖控制器經 `dismantleOrigin` 成功、registry 移除、這座艙的投影 lamp＝5；只停用、還有電時開始挖就被拒並送 `m9.mine_refused`。 |
| V28 | GT（M5 段） | 維度閘門與放置（[D-36]、[D-37]、[D-44]）：平行宇宙與走廊裡三種方塊對生存玩家的 `calcBlockBreakingDelta`＝0、投影艙的外殼與控制器挖不動；生存玩家開始挖投影艙的合金、艙門、控制器與走廊的艙門時，server 的 `AttackBlockCallback` 回 FAIL，玩家恰收到一則 `m9.mine_refused_projection`、沒有收到 `m9.mine_refused` 或 `maintenance.dismantle_requires_creative`（v1.1 技術席 T-M4）；在平行宇宙或走廊放置三種方塊失敗、物品不消耗、放置者收到 `m9.place_refused`，**生存與創造模式各一案**（v1.1 規格席 S-M6）；原版維度照常可放。 |
| V29 | GT（default） | 漏洞對策（6.1.8）：三種方塊在 `minecraft:wither_immune`、`minecraft:dragon_immune`、`minecraft:mineable/pickaxe`、`minecraft:needs_iron_tool` 中；爆炸抗性 3,600,000；在已登記、有電的原艙旁引爆 TNT：外殼、艙門、控制器都在、沒有掉落物；以 `World.breakBlock(pos, true, 凋零)` 對受保護的外殼格：方塊仍在、沒有掉落物（研究稿二 4.3 的途徑）。 |
| V30 | GT（default） | 合成與配方書（[Q25]、[Q26]、[D-39]）：伺服器的 recipe manager 有三個配方，3×3 格子照 6.1.4 的圖形放入材料時分別產出 8 個合金、5 個艙門、1 個控制器；少一格材料時不成立；三種方塊用正確工具挖掉回自己；玩家第一次拿到紫水晶碎片之後解鎖合金配方、第一次拿到合金之後解鎖艙門與控制器配方，進度不出現在進度畫面（隱藏）。 |
| V31 | JUnit | 方塊設定（[D-31]）：三種方塊的硬度 25、爆炸抗性 3,600,000、`requiresTool`、不生成怪物、活塞 BLOCK；合金 luminance 依 `deco`（文末修訂 R-4；精確值在 T7 之後）；`ModBlocks` 不引用 `ModItems`（canonicalizer JUnit 的 registry freeze 前提）。 |
| V32 | JUnit | client 端的攻擊判斷（[D-43]，v1.1 規格席 S-M7）：把 `ChamberMaintenanceInteraction.attack` 的 client 分支抽成純函式（輸入：遊戲模式、是否旁觀、方塊種類、client 端看到的 Controller 資料），逐一列舉：非創造、非旁觀的玩家攻擊三種方塊**一律 PASS**，包括 Controller 的 block entity 帶 chamber UUID、`instanceKind`＝PROJECTION 的組合（模擬之後加了 block entity 同步）；旁觀 FAIL；創造模式的結果與 M8 相同。另以原始碼守門：client 分支只經這個純函式回傳（比照既有 `MembraneStateTest` 的原始碼守門做法）。GameTest 的 fake 玩家只走 server，測不到 client 端；真 client 的生存挖掘由 H08 驗。 |
| V33 | JUnit；GT（default、M5 段） | 能量柱（[Q39]、[D-48]）：斷言照文末「修訂（2026-12-11，使用者第 37～40 題）」節的 R-10（V33）。 |
| V34 | JUnit；GT（default） | 走廊（[Q40]、[D-49]）：斷言照文末「修訂（2026-12-11，使用者第 37～40 題）」節的 R-10（V34）。 |

### 11.2 人工 smoke（執行前另獲代操作授權）

| ID | 內容 |
| --- | --- |
| H01 | 舊列逾時：開發 client 加 testmod 擋住準備（不縮短上限），從原艙出發後等滿 5 分鐘。看到等待提示（約每 10 秒）、逾時提示、門開著；親手關門才再出發。 |
| H02 | 一般門列逾時：同上，從投影艙經一般門出發。 |
| H03 | 出發被拒：兩人從艙 Z 出發、選門之後，甲先被送回 Z 艙、乙還在走廊（Z 的旅程仍佔用甲）；甲走進另一座原艙 A、在艙內關門：看到「有參與者還在另一趟旅程中」，約每 10 秒一次；比較器 7。另一次由甲點 Controller 關門：當下看到的是被拒原因，不是「條件已齊，等待啟動。」。乙返還、Z 的旅程不再佔用甲之後，A 照常出發。甲被送回之後仍有 QuantumState（A 的預覽才會通過），由 plan 核實（規格席 M-4）。 |
| H04 | 原地重建：去過某宇宙後拆除原艙（創造模式），原地同朝向重建；出發直到抽到那個宇宙（EXISTING）：不封存、艙內箱子保留；另一人原本困在那裡，之後從那座投影艙經 HOME 門回到新原艙。 |
| H05 | 外觀：門關時拼好的十字（艙外、艙內各看一次）、夜晚的亮度、6 種燈號、走廊側門與回家門不變、量子膜照舊；有 Sodium／Iris 時開著再看一次（沒有就記為未驗）；合金外殼的原艙與投影艙近看、遠看；v1.4 另看艙內與正面的裝飾、側牆外側、開門的門框、能量柱與走廊（文末修訂 R-10）。 |
| H06 | release JAR main-only（就是試玩版的 JAR）：實跑一趟出發與回家、看外觀；開一份 M8 存檔的複本，舊艙在供電與開關門後換成新外觀，基岩外殼轉成合金、裝飾出現；舊投影在修復之後裝飾出現。 |
| H07 | 回原艙的等待提示（[Q24]）：testmod 擋住 A 的核對，從投影艙選 HOME 門：看到「正在確認原艙能不能回…」約每 10 秒；超過 5 分鐘不取消；關門取消這趟。 |
| H08 | 純生存一輪（[Q21]、[Q25]～[Q27]）：新的生存世界，取得材料、合成合金、艙門、控制器（配方書在拿到紫水晶碎片、合金時出現），蓋艙、接紅石、喝藥、出發；回來之後斷電，用鐵鎬挖掉外殼一格；接回電，試著補回那一格與挖另一格（都不行，挖時看到 `m9.mine_refused`）；斷電、等約 1 秒之後補回；再挖控制器（拆除）。挖控制器與外殼時，真 client 上看得到裂痕進度、挖完掉落（V32 的 client 端規定；GameTest 測不到）；有電時開始挖，記下 client 端的實際樣子（裂痕是否照樣出現、挖到底時方塊是否短暫消失再回來，6.1.7 第 4 點，列第 14 節）。在平行宇宙裡試著挖投影艙（看到 `m9.mine_refused_projection`、沒有裂痕）與放置方塊（生存、創造模式都放不下）。挖下一個裝飾格（例如內壁光柱）掉一般合金、放下沒有裝飾（文末修訂 R-10）。 |
| H09 | （選做一次，v1.4）在 7×7×7 外面包一層紅石夾層與一層裝甲（9×9×9），正面留出門口與 Controller，照常出發、回家；不擋完成定義 (c)（文末修訂 R-10）。 |
| G01 | 材質截圖確認（5.6，含合金與名稱「自適應合金」）：使用者看截圖，確認或提出修改；通過的原話記入 M9 note。截圖集合含文末修訂 R-10 的追加項目。 |

### 11.3 完成門檻

**節錄** M9 note「沿用 M8 的常駐規則」⑥（fix2 讀取時在 note :523-541；note 仍由 controller 更新中，行號以節名為準）的完成定義四件事、(a) 的措辭說明、限制句與交付清單（:524-531），逐字照錄 note 目前的字句（[Ctl-fix2-6]，v1.1 規格席 S-M1）；⑥ 其餘各點（每片的審查、Minor 的處理、push 與 CI、結案文件、最後一個 task、沿用 M8 ⑤ 的其他條，:532-541）本文不重複，以 note 為準。本文與 note 不一致時**以 note 為準**。

> - 完成定義四件事：
>   - (a) 玩家用正常操作就能遇到並看到 M9 的五件事：準備逾時取消與等待提示、出發被拒的提示、重建後接管舊外殼、新外觀（含合金外殼，第 22、23 題）、生存模式取得材料、蓋出並拆除一座艙（合金外殼、門板、Controller；第 21～23 題追加）；
>   - (b) 最終 code pin 的本機 Windows 完整 run-all 自然 `END ALL exit=0`，同 SHA CI 的 Windows 各 job 全 success；
>   - (c) 人工 smoke 有結果；
>   - (d) main ff-only 與 tag `m9`，實際執行時各自另問。
> - (a) 的措辭是 controller 的換算，binding spec 起草時以本節為準。
> - 收斂裁示第 0 條的限制句照用：「不在這四件事裡的工作，除非是審查的 Critical／Important，一律不做。」
> - 下列三件是使用者裁示範圍內的交付，不算「這四件事以外的工作」：試玩版（第 3 題）、README 補寫權限的已知限制（第 12 題兩點，加上第 27 題一點）、外觀材質截圖交使用者確認（第 6 題）。這是 controller 的讀法，不是使用者裁示。

- (a) 的自動證明：V04、V05（逾時，只注入準備的 hold）、V07、V09、V13、V15、V19、V20、V23、V25～V28、V30、V32、V33、V34（「新外觀（含合金外殼、依位置的裝飾、能量柱、走廊）」與「蓋出並拆除一座艙」由 V24～V28、V30、V32～V34 涵蓋）；人工證明：H01～H05、H07、H08。
- 材質截圖確認（G01）通過、README 補寫、試玩版（11.4）完成，才算 M9 完成（三件交付；把它們列為完成門檻是起草者的讀法，第 16 節 B.14）。
- 各片的門檻依 M9 note「流程」節：production 改動走具名 RED→GREEN、plan 列出的 mutation、focused、Windows 本機完整回歸自然 `END ALL exit=0`、同 SHA CI 的 Windows 各 job success；只改測試、腳本或文件走一席審查、定向驗證與 CI；task 與整分支審查 C／I 清零、docs truth 齊全。
- 「完整回歸不得跨本機午夜」依 Step0b（[Q15]、[Q16]、[Q20]）修好並有跨日正例之後取消；在那之前照 controller 的執行規則。Step0b 不屬本 spec 範圍。

### 11.4 試玩版（[Q3]、[D-21]）

- 時機：最終 code pin 的 (b) 達成之後、合併 main 之前；H06 用的就是這個 JAR。
- 位置：repo 外 `C:\Users\Ben\Documents\QC-test-builds\<日期>-<短 SHA>\`（比照 M6 的 `2026-11-13-2255027`）。
- 內容：release JAR（main-only，不含 testmod；沿既有 artifact oracle）與它的 SHA-256；繁體中文的玩法說明：固定版本（Minecraft 1.21、Fabric Loader 0.17.2、Fabric API 0.102.0+1.21、Java 21）、安裝、玩法要點（出發、選門、回家、逾時、等待與被拒提示、原地重建、外觀、合成與配方、生存挖掘與拆除、舊艙轉成合金）、已知限制（含權限三點與 7.5 的降版）、「先備份世界再試」。
- 不 push 到 repo，不建 release。

## 12. 修改範圍與 T4 檔

T4 檔以 M8 note「沿用 M7 的常駐規則」⑥的清單為準（[R⑦]）。依 [R⑦]，plan 審查清零之後、實作之前，就要改的 T4 檔問使用者一次（第 17 節）。

| 檔（`src/main/java/dev/quantumchamber/` 底下，資源與腳本另註） | 預計 | T4 檔 | 理由 |
| --- | --- | --- | --- |
| `collapse/HomeClosure.java` | **要改** | 是 | 一般門列逾時：新增純決策 `prepareTimeout` 與事件入口 `onPrepareTimedOut`（guard、核對、mint、`latch`、`converge`）；`notifyClosed` 加 `PREPARE_TIMEOUT` 的提示分支；類別說明的入口清單更新。`decide`、`participantClose`、`onEntryStopped`、`converge`、B 收尾票都不改。HOME 列的等待提示不改它（[D-28]）。`entrySignal`（`:304-310`）不改，判定隨 `WorldChamberBlockView` 變寬（6.1.3）。 |
| `collapse/HomeRootFence.java` | 預計不改 | 是 | 前提：它只處理 `homeSelected()` 的列（`latchable`），不列舉 `CloseReason`（讀碼：`HomeRootFence.java:102`、`:236-238`）。HOME 列的等待提示不讀它。前提不成立而需要改時，改之前先問。 |
| `collapse/HomeRootTickets.java` | 預計不改 | 是 | 一般門列的準備不取 A 票；它只以 `closeIntent() instanceof Close` 判斷（`:108-118`），不看原因。HOME 列的等待提示只用 `HomePassage` 已在呼叫的 public `acquire`、`full`、`close`，不新增它的方法（[D-28]）。 |
| T4 testmod 檔（`M7HomeClosureGameTests`、`M7HomeClosurePhases`、`M7HomeChainPhases`、`M7HomeCloseWindowMixin`、`M7HomeFenceStartupProbe`、`M7HomeReceiptWindowMixin`、`M7NativeSaveFault`） | 預計不改 | 是 | 它們比對門只看 open 與 membrane（`M7HomeClosureGameTests.java:1571-1580`、`M7HomeClosurePhases.java:908-917`），以預設狀態蓋艙（`M7HomeClosurePhases.java:722-725`），新屬性的預設值不影響判定（推論）；不新增 `M7HomeClosurePhases.rows()` 的原生列（[D-22]）。`M7HomeClosurePhases.java:717-726` 以基岩建 A：結構判定永久接受基岩（6.1.3），不改；A 在 presence NONE 時可能被轉成合金，T4 的斷言只看門、標記方塊、journal、registry，不看外殼（研究稿二第 9 節 grep），plan 以 T4 各段實跑確認。要改時先問。 |
| `persistence/HomeSessionRecord.java`、`HomeJournalCodec.java`、`HomeJournalBudget.java`、`SessionRecoveryState.java` | 要改 | 否 | `PREPARE_TIMEOUT`、`PrepareTimedOut`、驗證、編碼、預算形狀（7.2）；`TerminalOrigin.PREPARE_TIMED_OUT`（2.3）。 |
| `collapse/CollapseService.java`、`OriginDoors.java` | 要改 | 否 | 舊列的逾時、取消退避、寫出結果不明時停止推進、收斂成移除時補上鎖、等待提示、上鎖事件 5（2.3～2.5、[D-29]）；開服提醒與解除提示字句（4.7、4.8）；`homeSessionAt` 的擁有者篩選（4.5）。 |
| `collapse/HomePassage.java` | 要改 | 否 | 一般門列的計時、逾時呼叫、取消退避、等待提示；HOME 列的等待提示（2.2～2.5、[D-28]）；對被接管外殼的門動作核對擁有者（4.5）；開服提醒（4.7）；`convergeProjection`（`:463-475`）讀到的紀錄是 SUPERSEDED 時略過，只把成功的寫入結果交給索引（7.1、[D-30]，v1.1 技術席 T-M1）。 |
| `collapse/DestinationPreparer.java` | 要改 | 否 | 等待類別（2.5）；site 對齊、接管步驟、接管後重讀 `known`（4.3）；修復寫 0 格時看「接管後還沒 checkpoint」的記號（[D-42]；記號放在兩個 `DestinationPreparer` 共用的 server instance 層，位置由 plan 定）。 |
| `collapse/ProjectionLedger.java`、`CollapseAuthorities.java`、`ProjectionProtectionIndex.java`、`HomeEndpointAuthority.java`（若需要擁有者查詢） | 要改 | 否 | schema 2、接管寫入（含上限時回 CORRUPT）、`writeProjection` 的前置判斷（SUPERSEDED 的判斷在 UNCHANGED 之前）、索引的 `reconcileSite`（7.1、[D-25]、[D-30]）；同位置查詢與接管判定（4.2）。 |
| `collapse/ProjectionWriter.java` | 要改 | 否 | 門目標帶位置、Controller 比對忽略燈號（[D-18]）；外殼目標改成文末修訂 R-3 的表（6.1.6、[D-46]）。 |
| `chamber/ChamberPowerCoordinator.java`、`ChamberSessionGateway.java`、`ChamberControllerBlock.java`、`QuantumBulkheadBlock.java`、`WorldChamberDoorAdapter.java`、`M7HomeFeedback.java`（或新的提示類別） | 要改 | 否 | 燈號、拼板、被拒提示（3、5）；`onUse` 的同 tick 被拒字句（[D-27]）；新屬性與 `withPanel`；gateway 的 `consumeStartRejection` 與 `deadChamber`。可新增 `chamber/DoorPanels.java`、`chamber/ChamberLamp.java`（名稱由 plan 定）。 |
| `registry/ModBlocks.java`、`registry/ModItems.java` | 要改 | 否 | 新增合金與它的物品；三種方塊的設定（6.1.2）與 luminance（5.4）；`ModBlocks` 不引用 `ModItems`。 |
| `superposition/SuperpositionSessionManager.java` | 要改 | 否 | 被拒原因的記錄（3.2，判斷與副作用不變）；`deadChamber`；接管判定需要的「只剩永久封存或沒有列」查詢；`exploreTrip` 擁有者篩選。 |
| `chamber/WorldChamberBlockView.java`（`ChamberCell`、`ChamberDetector` 只改 Javadoc） | 要改 | 否 | 合金也對到外殼格（6.1.3）。 |
| 新的合金方塊類別（名稱由 plan 定）、`chamber/QuantumBulkheadBlock.java`、`chamber/ChamberControllerBlock.java` | 要改 | 否 | `calcBlockBreakingDelta` 的維度閘門、非原版維度不能放置與 `m9.place_refused`（6.1.7）。 |
| 生存挖掘的 `PlayerBlockBreakEvents.BEFORE` 閘門（新類別，於 mod 初始化註冊）、`chamber/ChamberMaintenanceInteraction.java`、`chamber/ChamberLifecycleService.java`（若需要讓 `dismantleOrigin` 回報掉落的時機） | 要改 | 否 | 生存挖掘、生存拆除（6.1.7）；`AttackBlockCallback` 的 server 分支擴及合金與艙門、在開始挖時依定義判斷並送 `m9.mine_refused` 或 `m9.mine_refused_projection`；client 分支抽成純函式、非創造一律 PASS（[D-43]、[D-44]、V32）。 |
| `chamber/ChamberPowerCoordinator.java`（外殼轉換） | 要改 | 否 | 原艙分支與投影分支的外殼轉換（6.1.5、6.1.6）。 |
| `corridor/CorridorGeometry.java`、`corridor/SessionEntranceAllocator.java` | 要改（v1.4） | 否 | 走廊頁一般合金、入口艙用 `ShellTargets.target`（文末修訂 R-7）。 |
| `chamber/ChamberProtectionService.java` | 不改 | 否 | 保護規則不改，生存挖掘直接讀 `mayMutate`（6.1.7）。 |
| 資源：`assets/quantumchamber/blockstates/adaptive_alloy.json`、`models/block/adaptive_alloy_*.json`、`models/item/adaptive_alloy.json`、`textures/block/adaptive_alloy_*.png`；`data/quantumchamber/recipe/*.json`（3）、`loot_table/blocks/*.json`（3）、`advancement/recipes/**.json`（3）；`data/minecraft/tags/block/{mineable/pickaxe,needs_iron_tool,wither_immune,dragon_immune}.json`（4） | 要改 | 否 | 6.1.2、6.1.4、5.5。 |
| 文末修訂 R-12 表中的其他檔（`chamber/AdaptiveAlloyBlock.java`、`chamber/ShellTargets.java`、新的能量柱類別、`chamber/ChamberControllerBlock.java`）與裝飾的模型、材質（v1.4） | 要改 | 否 | 外殼依位置裝飾、能量柱（文末修訂 R-12）。 |
| 資源 `assets/quantumchamber/blockstates/*.json`、`models/block/*.json`、`textures/block/*.png`、`lang/zh_tw.json`、`en_us.json` | 要改 | 否 | 5.5、第 10 節。 |
| `README.md` | 要改 | 否 | 權限三點已知限制（6.2，含 [Q27]）；逾時、等待與被拒提示、原地重建（含「同一位置、同一朝向」）、外觀（取代 :184「不新增 renderer 或光源」）、外殼合金、配方與配方書、生存挖掘與拆除（含「補洞要先斷電」、投影艙與走廊挖不動、平行宇宙與走廊不能放置而且創造模式也一樣）、7.5 的降版表（標明推論、未驗證的列）；:91 的「狀態數由 10 變 20」改寫為 M9 的狀態數（bulkhead 520、Controller 24），並保留 client 與 server 要同版（規格席 M-9）；v1.4 另加外殼依位置的裝飾、能量柱、走廊改合金與文末修訂 R-11 的已知限制（含 [Q37]）。 |
| `scripts/verification/`（inventory 的 exact 集合、gate、README）、`.github/workflows/build.yml` | 要改 | 否 | 新案納入 exact 集合；M5 collapse 鏈新增一條（V17）。新增 CI 段、job 或分片依第 17 節先問。Step0b 已改的五支腳本不在本 spec 範圍。 |

不新增相依，不改固定版本。

## 13. 會因 M9 失敗的既有測試與處理

通則：
- 每一案寫出承接它的 V 編號。只允許下面寫明的精確替換；其他任何放寬，依 [R⑦] 先問。
- plan 的 Step 0 以 grep 逐案盤點下列「推論會失敗」的類別；新增的不在此表時，依通則處理。
- 外殼合金（6.1）牽動的既有測試在表末幾列（研究稿二第 13 節；本文抽查了其中的行號）。plan Step 0 另以 grep `"minecraft:bedrock"`、`isOf(Blocks.BEDROCK)`、`Blocks.BEDROCK.getDefaultState()` 逐案盤點（testmod 目前有 17 個檔引用 `BEDROCK`），並核 M6 same-seed 比較的取樣範圍是否含艙體（未核，[Ctl-fix1-19]）。

| 測試 | 失敗原因 | 處理與承接 |
| --- | --- | --- |
| JUnit `M7ExploreRecordTest.m7EnumsUnchanged`（`src/test/java/dev/quantumchamber/persistence/M7ExploreRecordTest.java:379-385`） | `CloseReason` 多了 `PREPARE_TIMEOUT`。 | 改名為「M9 的 enum 集合」：`CloseReason` 的期望清單在最後加 `PREPARE_TIMEOUT`，`Seal` 的期望不變；另加 `ExploreSeal` 不變。承接 V02。（[Q9]、D-4） |
| JUnit `MembraneStateTest.blockstateMapsEveryStateToExactlyOneModel`（`chamber/MembraneStateTest.java:463-501`） | 狀態數 20→520；關門且 `home_marker=false` 時依 `panel` 對到通用面板或十字模型。 | 期望數改為 520（open×membrane×home_marker×panel）；關門的期望模型改為：`home_marker=true` → home；`panel=0` → `quantum_bulkhead`；`panel=n` → `quantum_bulkhead_cross_n`；其餘斷言不變。承接 V18。 |
| JUnit `Minecraft121SettingsCanonicalizerTest.blockLeafRejectsForeignSourceBlock`（`universe/Minecraft121SettingsCanonicalizerTest.java:1474-1486`） | fixture 前提「只有原生 HORIZONTAL_FACING」不再成立。 | 前提改為「Controller 的每個 property 都是原生類別（`DirectionProperty`、`IntProperty`）」並列出兩個；「拿掉 source check 就會被 ACCEPTED」的證明不變（[D-16] 使它仍成立）。 |
| JUnit `M7HomeDoorLayoutTest` 的 digest（`corridor/M7HomeDoorLayoutTest.java:287-295` 的 `canonical`）與 `M7ExploreDoorLayoutTest`（`:216-221` 的 `describe`） | 方塊狀態字串多了 `panel=0`（bulkhead）與 `lamp=0`（入口 Controller），digest 改變。 | 精確替換：`panel=0`、`lamp=0` 比照既有的 `home_marker=false` 視同沒有這個屬性；並另加斷言「走廊幾何輸出的每個 bulkhead `panel` 都是 0、每個 Controller `lamp` 都是 0」，所以略過不會藏住差異。digest 期望值不變。承接 V19。 |
| JUnit `M7HomeFeedbackTest`（`src/test/java/dev/quantumchamber/chamber/M7HomeFeedbackTest.java:31` 的 `PREFIXES`） | 預計不失敗，但 m9 的 key 不在它的守門內（技術席 M-10）。 | 精確增加：`PREFIXES` 加 `message.quantumchamber.m9.`（不刪任何前綴）。承接 V08。 |
| testmod `M5GameTestSupport.projectionTarget`／`projectionMismatches`（`src/testmod/java/dev/quantumchamber/gametest/M5GameTestSupport.java:1063-1085`）與使用它的 M5 投影案例 | 測試自己寫的投影目標沒有門板位置、外殼是基岩；Controller 的燈號在協調後不是 0。 | 依本文更新目標：門格帶 5.2 的公式、外殼格是文末修訂 R-3 的表（測試端獨立實作，不讀 production）；Controller 格只比方塊與 `FACING`。案名、案數與其他斷言不變。承接 V19、V26。 |
| testmod 以 `M7HomePassageSupport.chamberSnapshot`（`src/testmod/java/dev/quantumchamber/gametest/M7HomePassageSupport.java:124-134`，整格 `BlockState`、含 Controller 的方塊狀態）做前後 `equals` 的「A 不變」斷言（技術席 I-2，[Ctl-fix1-5]）：`M7ExploreDepartureGameTests.java:453`（helper）、`:486-488`、`:594`；`M7ExploreTripGameTests.java:185`、`:230-231`、`:363`；`M7HomeDoorGameTests.java:754`、`:767-768`、`:906`、`:995-996`；`M7HomeEntryTripGameTests.java:657`、`:677-678`；`M7HomePassageGameTests.java:700`、`:707-709`、`:713-714` | 旅程中 A 的燈號會改變（例如 BUSY 時 3、結束後 1），A 的門格會被協調器補寫 `panel`；以一般合金蓋的 A 在登記後燈條格會被寫成 `strip=true`；快照的 `Map.equals` 會失敗。 | 精確替換：`chamberSnapshot` 記錄方塊狀態時把 `quantumchamber:chamber_controller` 的 `lamp`、`quantumchamber:quantum_bulkhead` 的 `panel` 與 `quantumchamber:adaptive_alloy` 的 `deco`、`facing` 設成預設值（只這四個屬性、只這三種方塊；v1.4 由 `strip` 改），其餘不變；`snapshotDiff` 跟著用同一個正規化。三個屬性的值另在 V19、V20、V25 以具名斷言核對。plan Step 0 以 grep `chamberSnapshot`、`snapshotDiff` 與其他以 Map 存 `BlockState` 的快照重新盤點（已查：`M5CollapseGameTests.java:1627` 的 `Map<BlockPos, BlockState>` 是 fixture 還原用，不是比對，不受影響）。 |
| testmod 中其他以完整 `BlockState.equals` 比對門格或 Controller 的斷言（例如 `M5UniverseProjectionGameTests.java` :305、:626、:1015、:1078 的 Controller 寫入與比對；`M5CollapseGameTests` 以預設狀態比對門的地方） | 推論：開關門後 `panel` 不是 0、協調後 `lamp` 不是 0。 | plan Step 0 逐案盤點；只允許精確替換為「忽略 `panel` 與 `lamp` 的比對」，並在該案或 V19、V20 另以具名斷言核對兩個屬性的值。 |
| testmod 以精確清單或空集合斷言 actionbar 的案例（規格席 M-7）：`M5UniversePassageGameTests.java:168`、`:178`、`:251-252`、`:1177`；`M7ExploreDepartureGameTests.java:155`；其他由 plan Step 0 以 grep `overlays()` 盤點 | PREPARE 超過 200 ticks 會送等待提示、`start` 被拒會送被拒提示，那些時段可能多出 `m9.*` 的 key。 | 精確替換：比對時濾掉 `message.quantumchamber.m9.` 開頭的 key（只濾這個前綴），並在 V07、V09 另以具名斷言核對 m9 的提示。 |
| 測試中讀「已拆除艙的永久封存列」的開服提醒 ERROR 的案例（例如 `M7SealReleaseGameTests.rebuilt_chamber_door_ignores_released_seal_after_restart_reapply`，`:305-350`；`M5CollapsePassage` 的 `SessionErrors.STARTUP_REMINDER` 系列） | 推論：原艙拆除之後的開服提醒改為 INFO（4.7）。`M7SealReleaseGameTests` 該案的第一次模擬開服在拆除之前（ERROR 照舊），第二次在拆除之後，但同一 instance 已提醒過、不再記，可能不受影響。 | plan Step 0 逐案核對；受影響的改斷言 INFO 一則、含「原艙已拆除」，並保留「解除佔地：」「封存紀錄保留在 journal」對原艙仍登記的情境（V16）。 |
| GameTest 或原生 phase 中，讓舊列或一般門列的同一個 PREPARE 段等待超過 6000 server ticks 的案例 | 推論：會被逾時取消。HOME 列不受影響（[Q24]）。 | plan Step 0 以 grep（hold 類 fixture 與 tickLimit）逐案確認；有的話改用 testmod 接點把上限調大（只在該案），不改斷言。 |
| JUnit `MembraneStateTest.everyOpenAndMembraneWriteGoesThroughTheBulkheadGuards`（`:569-617`） | 預計不失敗：門切換的 mutator 字面不改（[D-15]）。 | 不改；另加 `PANEL`、`LAMP` 的寫入守門（V18）。 |
| JUnit `MembraneStateTest.homeModelIsTheBulkheadModelWithOneExistingTextureSwapped`（`:536-555`） | 預計不失敗：通用面板與回家門的模型不改（[D-20]）。 | 不改。 |
| 預算 JUnit（`M7ExploreBudgetTest`、`M7HomeJournalTest`、`M7BudgetSpikeTest`、`M7ExploreBudgetScaleTest`）與 `M7ExploreCloseDecisionTest` | 推論：新形狀比既有峰值小，峰值的固定數值不變；`decide` 不產生新原因；`M7ExploreBudgetScaleTest` 比對兩種建構方式的成長值，不是固定數，預計不失敗（技術席 M-10）。 | 實作時逐案確認；峰值若改變，依實測更新並在報告寫明理由（不得因此放寬上限）。承接 V03。 |
| 既有 `PROJECTION_CONFLICT` 案例（`M5UniverseProjectionGameTests` :1066、:1126；`M7ExploreSealGameTests` :196；`M7SealReleaseGameTests` :279） | 預計不失敗：它們是 Controller 沒有 ledger 紀錄、或位置偏 3 格的相交，不是同一位置（4.2）；site 對齊只處理同一位置的已確認紀錄。 | 不改；V13 的對照組沿用。 |
| `scripts/verification/m7-inventory.json` 與 gate 的 exact 集合、M5 collapse 的鏈數與 phase 數 | 新增的案例與鏈。 | 同步更新；新段依第 17 節。 |
| 非 T4 的 testmod 蓋艙 fixture（以基岩蓋艙）：`ChamberGameTestBuilder.java:47`、`M5GameTestSupport.java:738`、`:1072`、`M5CollapseFixture.java:193`、`M5CollapseUnsupportedChain.java:176`、`M4CandidateRecoveryProbe.java:276`、`M2PersistenceProbe.java:107`、`M6ProfileProbePhases.java:564`、`M11PersistenceProbe.java:122`、`M12PersistenceProbe.java:143`（研究稿二第 13 節；後兩處由本文補） | 推論：登記之後外殼被轉成合金，前後快照或「外殼是基岩」的假設不成立；旅程結束後才轉時快照式比對會時有時無地失敗。 | 精確替換：fixture 改用合金蓋艙（判定接受兩種，語意不變）；保留少數刻意用基岩的 fixture 驗轉換（V25、V26）。`chamberSnapshot` 因此不必再忽略外殼材料。 |
| 以基岩斷言原艙外殼的地方：`M1ChamberGameTests.java:621`、`:1342-1343`；`M11PersistenceProbe.java:112`；`M12PersistenceProbe.java:104` | 登記時外殼被轉成合金。 | 精確替換：斷言改為「外殼格是基岩或合金」（`WorldChamberBlockView` 的外殼格），語意（拆除不自動刪外殼、活塞推不動外殼）不變。承接 V24、V25。 |
| 以基岩斷言投影外殼的地方：`M5UniverseProjectionGameTests.java:460`、`:533`、`:766`；`M5CollapseWindows.java:811`、`:824`、`:849`、`:1331`、`:1431`、`:1438`（磁碟證據的方塊名 `M5CollapseFixture.BEDROCK`＝`"minecraft:bedrock"`，`M5CollapseFixture.java:81`）；`M5CollapseRevisitChains.java:113` | 投影的外殼目標改成合金。 | 精確替換：期望的方塊改為合金（`quantumchamber:adaptive_alloy`），斷言的時點與其他條件不變。承接 V26。 |
| `M1ChamberGameTests.java:644-650`（生存模式攻擊已登記、停用的原艙 Controller 不拆除） | 生存拆除的語意改了：OFF、已協調、閒置時生存可以拆（6.1.7）。 | 改寫：該案的情境（停用但 OFF 是否成立）依新定義分兩案：有電或未核對時仍不拆除（原斷言）；OFF、已協調時會拆除（新斷言，V27）。不得刪掉「有電時不拆除」的斷言。 |
| `MembraneStateTest` 與其他依 `Settings.copy(BEDROCK)` 推得的方塊設定斷言（若有） | 三種方塊的設定改變（6.1.2）。 | plan Step 0 盤點；只允許改成 6.1.2 的新值，承接 V31。 |
| 不用改：`M6RandomProbePhases.java:1057` 與 `scripts/verification/m6-universe-probe.ps1:372`（世界底層的原版基岩，y=−64） | — | 不改（研究稿二第 13 節）。 |
| v1.4：文末修訂 R-13 列的測試（`strip` 改成 `deco`、`facing` 的 JUnit 與 GameTest、狀態總數、INFO 格數、走廊的基岩期望與 digest、M2 走廊的 9 處基岩斷言等） | 見文末修訂 R-13 | 只允許修訂 R-13 寫明的精確替換。 |

## 14. 不在範圍與已知限制

- 第 1.4 節的不做項目。
- **逾時的計時**：只在記憶體，伺服器每次重啟都重新起算；每 5 分鐘內重啟一次的伺服器不會逾時。伺服器變慢時 6000 ticks 比 5 分鐘長。
- **退避期間到期而之後必封存**（一般門列，2.6 最後一點）：要等退避結束（最多約 12000 ticks，期間門是開的）才封存，所以這種情況超過 5 分鐘才結束。另外，在當站權威的技術等待（WAIT）中逾時、之後權威才永久失效時，逾時的收尾一樣收不了尾，和 M7／M8 既有的「WAIT 中參與者關門」是同一類，修正要改 `HomeClosure.converge`，不在 M9 範圍。
- **取消寫出結果不明期間**（一般門列）：B 門維持準備中的樣子，參與者開門被拒、斷電也不會退回 WAITING，要等 journal 重試成功；這是 2.3 與 M7 的既有設計，只是現在由系統發起。
- **回原艙 A 的等待**（HOME 列）：沒有上限，A 一直確認不了時要玩家自己關門取消（[Q24] 所選說明的代價）。
- **逾時取消寫不出去**：退避期間這趟照常準備；若通道先開，這趟照常走完。journal 停寫（`pendingRestartRequired`）時取消也寫不成，直到重啟（M8§7.4 情況二的既有窗口）。
- **逾時取消之後**：目的宇宙（NEW 的配置、物化、discovery）與已寫的投影都保留，比照參與者關門；下一趟重新抽候選。舊列終局確認後、Controller 所在 chunk 存檔前當機，latch 可能遺失一次（M7 v1.6 A 已知窗口）；舊列取消的寫出結果不明、重啟之後才收斂成移除時，也不設 latch（[D-29]）。
- **等待提示**只給艙內的參與者；艙外的參與者看不到。
- **出發被拒**：競態造成的拒絕不提示（3.2 最後一列）；ARMING 寫出結果不明時回 STAGING，不提示。點 HOME 門時 B 側預檢失敗、`admitHome` 被全域暫時條件拒絕（M7 note :389-390）仍沒有提示，不在 [Q10] 的出發範圍。
- **原地重建只限同一位置、同一朝向**：位置或朝向不同、只與舊外殼相交時，依 [Q17] 照舊永久封存，不覆寫；README 與解除提示寫明要同一位置、同一朝向。M7 v1.6 D 的解除路徑仍適用。
- **接管要等**：舊艙已拆除但還有一般門旅程在進行時，新艙到那個宇宙要等，最多 5 分鐘後取消這趟（[Q18]）。
- **接管寫入未確認的期間**：接管寫入 WRITE_FAILED 之後、本艙下一次準備（或重啟）之前，保護索引仍是舊艙的紀錄：那座外殼照舊受保護，困在裡面的人仍不能出發；本艙這趟是可重試的封存（[D-25]）。顯示：本艙這趟是舊列時，照舊顯示 Dead Chamber（燈號 5）；是一般門列時，ledger 收斂之後它的 `convergeProjection` 會把本艙的 COMPLETE 加進索引，同一位置有舊、新兩筆，`uniqueSite` 回空，顯示未核實（燈號 0），直到本艙下一次準備做 site 對齊（v1.1 技術席 T-M1，第 9 節）。
- **從沒完成的舊外殼的艙內**：被接管者只有 PENDING、舊外殼的 Controller 不在（舊艙的第一次寫入沒做或沒寫完）時，接管不清空艙內（[Ctl-fix1-2]）：原地的地形或殘留方塊照留，玩家要自己清出空間才能在那座投影艙集合出發。跨越者落在門口的開門格，不會因此落進方塊（推論，4.4）。寫在非玩家實體身上的外殼格照 M5§9.2 :552 交原版處理。
- **接管之前的 COMPLETE**：被接管者只有 PENDING 時，新艙的紀錄在方塊寫出之前就是 COMPLETE（4.4），外殼位置上原本的方塊從那時起受保護；這趟若在修復之前取消，下次新艙再去時修復。同一個 server instance 內，接管之後（含接管寫入 WRITE_FAILED、收斂之後的重試）第一次 READY 之前一定有一次 checkpoint（[D-42]）；記號只在記憶體，接管確認之後、checkpoint 之前重啟時遺失，這時依磁碟上的外殼決定修復寫不寫格（第 9 節，推論）。
- **接管後的舊 Controller 記號**：舊外殼的 Controller 若留著 M7 的 B latch、M7 時期的重試記號或 `ActivationBlocked`，第一次從那座投影艙出發前要有人親手開關一次門（推論，4.4）。
- **連續重建**：被接管的紀錄只增不刪，ledger 的筆數上限照舊（`ProjectionLedger.MAX_ENTRIES`）。
- **既有的不唯一紀錄**：「已拆除艙的 PENDING（Controller 沒寫成）」與新艙的紀錄在同一 Controller 位置、朝向不同時，不在接管範圍，新艙在那裡的投影仍可能未核實（推論，極少見；M8 以前就存在）。
- **降版**：見 7.5。有接管過的存檔用 M8 開，所有投影艙會變成未核實、新旅程被永久封存，README 要寫明；表中標「推論、未驗證」的列照實寫。
- **外觀**：
  - 光照讓艙附近不生成敵對生物；Controller 燈號 12、15 時，附近的雪與冰可能融化（原版推論）。
  - 舊艙在第一次協調、開關門或投影修復之前顯示未拼好的面板與熄滅的燈；沒有人去過的 Dead Chamber 在它的區塊載入並刷新之前也一樣。
  - 未拼好的艙（未登記、沒開關過門）顯示通用面板。
  - 永久封存而仍佔住的投影艙，比較器是 11（M7 v1.6 E :526），燈號因此是「旅程中」；原艙已拆除時也一樣（不是 Dead 燈號），因為 presence 仍是 COLLAPSE（推論：`SuperpositionSessionManager.localPresence`，`:161-190`）。這和 [Q5]「含 Dead Chamber 的外觀」在這種情況下不同（第 16 節 B.13）。被新艙接管之後不再如此（4.5）。
  - Controller 往艙內的那一面看不到（貼著天花板外殼格），燈條只在正面（與截圖時決定的底面）。
  - Sodium／Iris 下只做 H05 的人工檢查；現有的光影證據只有 2026-09-30 一組（研究稿 C4）。
  - 不是自發光：暗處只靠方塊光照與明亮材質（[Q7]）。
- **外殼轉換**：只在閒置（presence NONE）或永久封存已依 M7 v1.6 D 解除之後轉（舊列、HOME 列、一般門列的封存都一樣，[Ctl-fix2-2]）；永久封存而還沒解除的原艙維持原本的外殼（[Ctl-fix1-20]）；沒再去過、沒載入的投影一直是基岩（沒有人看得到）；轉換中當機留下混合外殼，判定照樣有效（6.1.5、6.1.6）。
- **裝飾**：只在文末修訂 R-3 的位置；未登記的艙在登記之前沒有裝飾；旅程中不補（裝飾格被換掉時，等旅程結束、閒置時補）；裝飾不隨艙的狀態變化（能量柱除外，文末修訂 R-8）。
- **生存挖掘**：開服或區塊載入後約 1 秒（第一次協調之前）挖不動；已登記的艙挖掉一格之後（A0r），重新供電會恢復保護，要先斷電、等 OFF 才補得上（README 寫明）；投影艙與走廊一律挖不動（看到 `m9.mine_refused_projection`）；平行宇宙與走廊不能放置三種方塊，創造模式也一樣（[Ctl-fix2-4]：收掉了 M8 以前創造模式能在宇宙或走廊放門板與控制器的能力；指令照舊能放）（6.1.7）。
- **挖不動時 client 端的樣子**：原版維度裡被拒時，client 不知道電位與核對狀態，仍照原版顯示裂痕；挖到底時方塊可能在 client 端短暫消失、再由 server 還原（原版推論，未核，H08 記錄實際情形）。開始挖的那一刻 server 就送 `m9.mine_refused`，所以玩家看得到原因（6.1.7 第 4 點、[D-43]）。
- **`/setblock … destroy`**：管理員指令可能讓受保護的方塊掉落（原版推論，6.1.8）。
- **v1.4（外殼裝飾、能量柱、走廊、9×9×9）**：見文末「修訂（2026-12-11，使用者第 37～40 題）」節的 R-11。
- **投影與原艙同一種合金**（[Q29]）：投影艙在外殼上看不出和原艙的差別，靠位置與燈號分辨；截圖確認時若要另一種樣子，依 [R⑦] 先問。
- **權限**：不做，沒有排程（6.2）；README 已知限制補寫三點，含 [Q27]：多人伺服器上任何人都能挖走別人沒通電、閒置的艙並拿走方塊，那座艙的投影變成 Dead Chamber。
- **M8 已知限制**：出發條件都齊、卻在最後被拒時沒有提示、比較器停在 7（README :165；M8 note 技術債表 :854 的提示部分），改為已處理（第 3 節）；同列的「每 20 tick 重走一次暫占與讀檔」不在範圍（[Q10]「只讀狀態、不改出發邏輯」），照舊列在技術債表。其他照舊。

## 15. 取代與補充的既有條款

| 條款 | 處置 |
| --- | --- |
| M5§9.1 :529（「沒有劇情上的逾時，也不重抽。超過 600 ticks 仍未完成時記一次 WARN，然後繼續等；期間參與者可以依 §7.3 關門結束。」） | 取代「沒有劇情上的逾時」：舊列的 PREPARE 段滿 6000 ticks 逾時取消（第 2 節）。「不重抽」「600 ticks WARN」「關門結束」照舊。 |
| M5§9.2 :551（玩家擋住時「下一個 tick 再試，併入 §9.1 的 600 ticks WARN」） | 補充：舊列與一般門列受 6000 ticks 上限約束。 |
| M5§9.2 :554（「目的 volume 已經有另一座艙的 COMPLETE 投影時（例如原 Origin 拆除後，在同位置新建的艙），進 SEALED(`PROJECTION_CONFLICT`)，不覆寫。」） | 取代括號內的例子與該情況的處置：另一座艙已拆除、同一位置時，沒有進行中旅程就接管（第 4 節），還有進行中旅程就技術等待（4.2，[Q18]，計入 5 分鐘上限）；位置或朝向不同的相交與其餘情況照舊 `PROJECTION_CONFLICT`、不覆寫（[Q17]）（規格席 M-13）。 |
| M5§2 :52（永久失敗包含「投影位置衝突」） | 補充：同一位置、可接管的舊外殼不再造成封存。 |
| M5§6 :319（roll-forward 寫入「重啟後為什麼合法」表的「projection COMPLETE｜方塊、驗證與原生存檔 checkpoint 都已完成」）、M5§9.2 :546（「以上都成功，才 checked 改為 COMPLETE。」） | 補充：接管寫入讓新艙的紀錄在方塊寫出之前就是 COMPLETE（4.3 第 3 步、[D-8]）；被接管的外殼視為新艙已完成的投影；接管之後第一次 READY 之前一定有一次 checkpoint：修復寫了格照 M5§9.2 的修復規則，寫 0 格也因「接管後還沒 checkpoint」的記號而 checkpoint（4.3 第 4、5 步、[D-42]，v1.1 技術席 T-I1；記號在接管寫入 WRITTEN 或 WRITE_FAILED 時設，v1.2 技術席 T2-I1）。:319 的表補一列「接管寫入（SUPERSEDED＋本艙 COMPLETE）｜同一個 instance：接管之後（含接管寫入 WRITE_FAILED、收斂之後的重試）第一次 READY 之前一定 checkpoint；重啟之後下一次 PREPARE 一律走修復，磁碟上的外殼不完整時修復寫格、checkpoint 才 READY，已完整時存下的就是有效的外殼」。一般的第一次寫入照舊。 |
| M5§10.1 :596（「bulkhead 是 `Settings.copy(Blocks.BEDROCK)`（`main/registry/ModBlocks.java:18`），所以要依 state 覆寫 opacity、face culling、`suffocates` 與 `blockVision`…」） | 補充（v1.1 規格席 S-M4）：三種方塊改成 6.1.2 的設定，不再 copy 基岩（`copyShallow` 或 `create()`）；依 state 覆寫 opacity、face culling、`suffocates`、`blockVision` 的要求照舊（`QuantumBulkheadBlock.java:54-57` 不受影響）。 |
| M5§9.2 :536（「shell 用 bedrock。」）、:547（修復只修不變量 cell） | :536 取代：shell 用合金，Controller 左右兩格是 `strip=true` 的燈條（6.1.6、[Q28]）；舊的基岩投影在修復或載入時轉成合金，結構判定接受兩種。:547 照舊（外殼轉換也是修復不變量 cell）。 |
| M5§5 :244-248（checked 終局「只接受四種起點」） | 補充第五種起點：PREPARE 逾時（`TerminalOrigin.PREPARE_TIMED_OUT`，判定同第 3 種）。 |
| M5§9.3 :575（「Origin 拆除之後：projection ledger 的 entry 保留，投影照樣受保護，也就是 inert 的 Dead Chamber（不變量 17、18）。」） | 補充：在原地同位置重建的新艙到那個宇宙時，接管那座 Dead Chamber；被接管的 entry 改為 SUPERSEDED、保留，不刪。設計文件 §4.3（`D:406`）與不變量 17、18（`D:875-876`）的「不能經被切斷的錨點恢復」維持：接管是新錨點登記，舊錨點不恢復。 |
| M5§9.3 :577（投影 Controller「是 inert 的：比較器 0」） | 補充：燈號是外觀，比較器照 M7／M8 的對照表（5.3、5.7）。 |
| M5§6.5、`ProjectionLedger` 的「Status 只能 PENDING→COMPLETE；不刪除 entry」（`ProjectionLedger.java:21`） | 補充：schema 2 新增終態 SUPERSEDED，只經接管寫入；接管寫入可讓本艙的新 key 直接是 COMPLETE；不刪除 entry 照舊（7.1）。 |
| M5§10.8 訊息表 | 補充：第 10 節的 M9 提示。 |
| M7 v1.6 A :424-428（「上鎖事件（只有這四種）」） | 補充第 5 種：舊列 PREPARE 逾時的 checked 終局確認之後、排入改門之前（含同一 instance 內收斂成移除時，[D-3]、[D-29]）。一般門列的逾時已在事件 4（所有 CloseReason）之內。 |
| M7 v1.6 D :505-507（解除後封存列保留、ERROR 照舊、原艙座標的門權威） | 補充：已拆除艙的永久封存列，開服提醒改為 INFO（4.7）；門權威擴及「被接管的投影外殼只認擁有者」（4.5）。封存列不歸檔、不刪除照舊（[Ctl-1]）。 |
| M7 v1.6 E :520（放 M8 的四項） | 已由 M8 改為下一個 milestone；M9 做其中「等待上限與狀態提示」「原地重建艙」，權限不做也不排程，離線參與者另開（[Q2]、[Q12]）。 |
| M7 v1.6 E :521（「只記為已知行為（[U3]）：PREPARE 無限等待、…」） | 取代「PREPARE 無限等待」：舊列與一般門列有 5 分鐘上限；HOME 列仍沒有上限，但有等待提示（[Q24]，2.5）。「投影清空容器、不調整 Y」照舊。 |
| M7 v1.6 E :525（「解除後的封存列留在熱 journal；原地重建後抽到舊艙去過的宇宙，可能再次封存（D 節，原地重建屬 M8）。」） | 前半照舊（[Ctl-1]）；後半取代：同一位置、同一朝向的原地重建改為接管（第 4 節）；位置或朝向不同時照舊封存（[Q17]）。 |
| M7 v1.6 E :526（「HOME 永久封存只解除 A。B 投影的 presence 仍是 COLLAPSE（比較器 11），不能再從那座 B 出發。」） | 補充：那座 B 被原地重建的新艙接管之後，以新擁有者的列判斷 presence，不受舊艙永久封存列影響，可以出發（4.5、V16）；沒被接管的照舊（規格席 I-4）。 |
| M7 v1.6 E :527（「…艙殼是原版基岩，Controller 與門是基岩硬度，生存模式仍拆不動，指令與創造模式可以改。解除佔地的動作是移除 Controller，沿既有規則只限創造模式（權限屬 M8）。」） | 取代：艙殼是合金（或尚未轉換的基岩）；合金、艙門、控制器在 OFF、已核對、閒置時生存可挖（6.1.7）；解除佔地可由生存模式挖控制器（走 `dismantleOrigin`）或創造模式攻擊；括號「權限屬 M8」取代為權限不做、沒有排程（6.2）。 |
| M7§8 :212（「HOME全程不調用A的FIRST_WRITE、COMPLETE修復、interior清空、投影checkpoint或門／量子膜寫入。」）、M7 範圍裁示第 6 題選項說明（「不重建、不寫入 A 的任何方塊」，M7 note :3460，適用於 A 不能用時）、M8 :290（「目的端不讀、不寫 A」）、M8 V07 :689（「全程 A 的方塊與容器內容不變」）、本文 V05 的「A 的方塊不變」 | 補充（技術席 I-2，[Ctl-fix1-5]、[Ctl-fix1-16]）：這些條款排除**外觀維護寫入**：Controller 的 `lamp`、門板的 `panel`（5.2、5.3），以及外殼的轉換與裝飾（合金的 `deco`、`facing`；6.1.5、文末修訂 R-5、[Q28]、[Q38]；只在 presence NONE 或永久封存已解除、結構完整時，所以旅程中 A 的外殼不變，A 不能用（結構不完整）時也不轉、不補）。它們都由供電協調寫，不屬於旅程對 A 的寫入；其他方塊、門的 open／membrane 與容器照舊不變。測試：快照依第 13 節精確替換（忽略 `lamp`、`panel` 與合金的 `deco`、`facing`；fixture 改用合金蓋艙），三個屬性另以具名斷言核對（V19、V20、V25），轉換以 V25 核對。 |
| M7§9.2 的 CLOSE 驗證表（:276-283） | 補充一列：`PREPARE_TIMEOUT`｜一般門列 COLLAPSING 的實際 PREPARE；`{Kind:"PREPARE_TIMEOUT",ObservedAtGameTime:long}`，closed≥observed≥commit｜Stop 空；timing −1、Crossed 空；OPEN。只限 RecordVersion 3、`Destination=UNIVERSE`（7.2）。 |
| M7§11 的提示 | 補充：HOME 列 PREPARE 的等待提示（`m9.home_wait.root`、`m9.prepare_wait.confirming`，2.5、第 10 節）。 |
| M8 D-23（:606）「M7 的 `Seal`、`CloseReason` enum 不加值」、M8§5.5 :307「不新增 enum 值」 | 取代 `CloseReason` 的部分：加 `PREPARE_TIMEOUT`（[D-4]）；`Seal` 不加值照舊；封存原因在 Explore 的設計照舊。 |
| M8 V01（:683）「M7 的 `CloseReason`、`Seal` 值的集合不變」 | 由本文 V02 取代。 |
| M8 D-5（:588）SOURCE「不必在共用 enum 加值」 | 理由的這一句不再成立；SOURCE 列的處置不變（SOURCE 不逾時）。 |
| M8 :71、:82（Dead Chamber 的定義：「這時這座艙的所有投影都不能再出發」）、:356（「旅程結束後：抵達站的新投影與原本各站都是 Dead Chamber，不能再出發。」） | 補充：被原地重建的新艙接管的那一座，不再是舊艙的投影，也就不是 Dead Chamber（4.4、1.5.3 的 B8）；舊艙其他沒被接管的投影照舊（規格席 I-4、M-13）。 |
| M8 R-1（投影艙第一次出現：範圍內的玩家死亡、非玩家實體移除） | 補充：同一位置有可接管的舊外殼紀錄時（含被接管者只有 PENDING、Controller 不在），一律走接管與修復，不走第一次出現（4.3、4.4）。[Q11]、[Q19] 是比 M8 R-1（2026-12-08）晚的裁示，在接管的情況優先（[Ctl-fix1-2]）。沒有任何舊外殼紀錄的位置照 R-1。 |
| M8 第 10 節提示表（:657-671） | 補充第 10 節的 15 則。 |
| M8 第 14 節 :788-791（延到下一個 milestone）、:793（「沿用的已知行為（M7 v1.6 E）：PREPARE 無限等待、…」） | :788-791：等待上限與狀態提示、原地重建在 M9 做；權限不做、不排程；離線參與者另開。:793：「PREPARE 無限等待」取代為 5 分鐘上限（舊列與一般門列）；HOME 列仍無上限但有等待提示（[Q24]）。 |
| M8 R-5 :1067（「第 14 節的『PREPARE 無限等待』仍然成立」）與 :1068（鄰接區塊實體檔損壞時「會一直等」） | 取代：舊列與一般門列等待最多 5 分鐘後取消這趟。 |
| M8 R-1 第 9 點（重做與修復照舊等人） | 補充：接管後的修復也照這一點；舊列與一般門列受 5 分鐘上限約束。 |
| [Q5] 選項說明的「基岩外殼與尺寸不變」 | 「基岩外殼」由 [Q22]、[Q23] 取代（外殼改成合金，6.1）；「尺寸不變」照舊（5.1）。 |
| 設計文件 `D:18`、`D:132`（「bedrock or a bedrock-derived mod structure」）、`D:153`、`D:158`、`D:160`、`D:162`（「A survival-friendly construction ritual/recipe … must not be invented silently by the code agent」）、`D:166`、`D:170`、`D:1491`、`D:1509`（資源包換基岩材質會影響外殼）、`D:2303`、`D:2307`（生存取得列為開放問題）、`D:2330`（Dead Chamber「unchanged bedrock shell」）（研究稿二 2.6；本文核對了 :132、:162、:166、:1491、:1509、:2307、:2330，其餘未逐行核） | 取代：外殼是合金（`D:132` 的「bedrock-derived mod structure」範圍內）；生存配方由使用者 [Q25]、[Q26] 裁示，不是 code agent 自行發明（`D:162`、`D:2307`）；`D:1509` 的「資源包換基岩材質會影響外殼」不再成立（外殼是 mod 方塊）；`D:2330` 的 Dead Chamber 外殼改為合金（外觀靠燈號 5）；`D:1491`「保護不能只靠基岩硬度」照舊成立（保護仍由 `ChamberProtectionService` 與索引負責）。 |
| M1.2 spec :27（「不改原生基岩強度；目前拆改驗證使用創造模式。」） | 補充：原版基岩的強度照舊不改；艙改用合金，生存可挖（6.1.7）；拆改驗證另加生存模式（V27、H08）。 |
| T4 檔 `HomeClosure.entrySignal`（`collapse/HomeClosure.java:304-310`）以 `ChamberDetector`＋`WorldChamberBlockView` 判 B 的結構 | 補充（[Ctl-fix1-16]）：T4 檔不改；它的判定隨 `WorldChamberBlockView` 變寬（外殼格接受合金），比照 M8 plan :483 不改 T4 檔本身的做法。 |
| README :47（「也可以在原地重建，新艙取得新的 UUID。」）、:91（「量子艙門多了一個方塊狀態屬性（HOME 門標記），狀態數由 10 變 20」）、:184（「…使用一般模型與原生材質，不新增 renderer 或光源。」） | :47 補充接管與「同一位置、同一朝向」；:91 改寫為 M9 的狀態數（bulkhead 520、Controller 24），保留同版要求；:184 改寫為新外觀（一般模型、mod 材質、方塊光照，不新增 renderer；外殼是合金，不再「保留基岩底層／外框」）。 |
| 設計文件 `D:383` 與不變量 16（`D:874`）「all projections become inactive」 | 不在本文處理（M7／M8 已改成停用只鎖回家門，研究稿列出）；README 與 M8 的記載為準。 |
| v1.4：文末「修訂（2026-12-11，使用者第 37～40 題）」節的 R-14 列的條款 | 見 R-14。 |

## 16. controller 讀法與決定（待使用者知悉）

**A. controller 的決定（不是使用者裁示），本文落實：**
1. [Ctl-1]：已解除的永久封存列照 M7 v1.6 D 留在熱 journal，不碰 T4 檔；只改開服提醒的字句與等級（4.7）。
2. [Ctl-2]：`PERMANENT_RELEASE_HINT` 的「也可以在原地重建」在接管後成立；字句改寫見 4.8（起草者提案，含 [Q17] 的「同一位置、同一朝向」）。
3. 權限不做、沒有排程；README 的「留在」讀成「補寫」（M9 note「權限：現況與做法」）。
4. 三件交付（試玩版、README 補寫、材質截圖確認）屬範圍內（M9 note ⑥）。
5. [Ctl-fix1-1]：第 17～19 題的使用者答案與 v1.0 的讀法一致；v1.0 的第 16 節 B.1、B.2 與第 17 節第 1 項改為引用這三題原文（本節 C）。
6. [Ctl-fix1-2]：[Q11] 所選說明「艙內東西保留；…不會壓死人」適用於所有接管，包括被接管者只有 PENDING 的情況：接管一律不清空艙內、不走 M8 R-1 的第一次出現。本艙已有 PENDING、被接管者有 COMPLETE 時，同一筆接管寫入把本艙前進為 COMPLETE；被接管者只有 PENDING 時只寫外殼、Controller 與門、不清艙內、只在要寫的格上有非旁觀玩家時等待、不致死；從沒完成的外殼的艙內殘留照留（第 14 節）。[Q11] 在舊外殼存在時優先於 M8 R-1（第 15 節）。本文以「接管寫入一律把本艙寫成 COMPLETE、之後只走修復」落實（[D-8]）。
7. [Ctl-fix1-3]：開服提醒採 INFO（4.7、V16）：原艙已拆除之後不需要管理員處置，每次開服記 ERROR 會誤導。
8. [Ctl-fix1-4]：技術席 C-1 從審查建議擇一或更好的做法；本文選 site 對齊（[D-25]，起草者的選擇，理由與替代方案見第 8 節）。
9. [Ctl-fix1-5]：燈號與拼板是 [Q5] 選的外觀，必然會寫 A 的 Controller 與門的方塊狀態；M7「成功回到 A 不寫入 A 的方塊」、M8 :290、M8 V07、本文 V05 的「A 的方塊不變」排除 `lamp` 與 `panel`（第 15 節）；快照的使用處精確替換（第 13 節）。
10. [Ctl-fix1-6]：同一 tick 由 Controller 關門的玩家只看到 M9 的被拒提示（3.3、[D-27]、V09、H03）。
11. [Ctl-fix1-7]：新增「玩家可見狀態機」（1.5），燈號、比較器值、提示表以它為準。
12. [Ctl-fix1-8]：新增生存取得一節（6.1）；先寫骨架，之後依第 22～27 題與研究稿二寫完整（A.15～A.23）。
13. [Ctl-fix1-9]：規格席 I-1 原本要等使用者答覆；使用者已在第 24 題裁示（本節 C.4）。
14. [Ctl-fix1-10]：規格席 M-8 的四點補進本節 B（B.11～B.14）；其餘 Minor 照審查建議處理；第 17 節保留 plan 階段才問的三項。
15. [Ctl-fix1-11]：合金方塊 `quantumchamber:adaptive_alloy`，zh_tw「自適應合金」、en_us「Adaptive Alloy」（材質截圖確認時可改名）；無方塊屬性（之後依 [Q28] 加 `strip`，A.26）、不發光（燈條格除外，[D-41]）、硬度約 25、需鐵鎬以上、爆炸抗性 3,600,000、掉落自己、加入 `wither_immune` 與 `dragon_immune`；艙門與控制器同樣改成生存可挖、掉落自己（研究稿二 4.1～4.3，含凋零的掉落複製漏洞對策）（6.1.2、[D-31]）。
16. [Ctl-fix1-12]：結構判定永久逐格接受基岩與合金（可混）；這是相容，不改變「舊艙要轉成合金」的結果（6.1.3、[D-32]）。
17. [Ctl-fix1-13]：舊原艙：協調器在研究稿二 5.1 的條件下、`reconcile` 之前轉換基岩格；當機留下混合外殼、下次刷新補完；presence 不是 NONE（含永久封存）時不轉，解除之後才轉（6.1.5、[D-33]；「解除之後」的意思由 A.24 定案）。
18. [Ctl-fix1-14]：舊投影：`ProjectionWriter` 的外殼目標改成合金，加上協調器投影分支轉換已載入的投影；不強制載入宇宙。投影造型照 [Q23]「可以科幻一點」：合金材質可以有投影專用的變體，由材質截圖確認決定，spec 只定資產清單（6.1.6、[D-34]）。之後由 [Q29] 定為不做變體（A.27）。
19. [Ctl-fix1-15]：生存挖掘：研究稿二第 7 節的定義（`mayMutate`＋原版維度＋Controller 沒有紅石輸入＋挖 Controller 時 `permitsRemoval`），維度閘門用 `calcBlockBreakingDelta`、玩家閘門用 `PlayerBlockBreakEvents.BEFORE`，生存拆 Controller 重用 `dismantleOrigin`；非原版維度不能放置合金、門板、Controller；走廊維持基岩（6.1.6、6.1.7、[D-36]～[D-38]；v1.4 由文末修訂 R-7 取代：走廊改合金）。不能放置是看得到的玩法限制，A.33 定為含創造模式（收掉了 M8 以前創造模式能在宇宙或走廊放門板與控制器的能力）；回報使用者時一併說明（v1.1 規格席 S-M6）。
20. [Ctl-fix1-16]：契約：第 15 節把 `lamp`、`panel`、外殼材料三種外觀維護寫入（[Q28] 之後加上燈條的 `strip`）合併成一個「A 的方塊不變」的例外；T4 檔不改，只寫明 `HomeClosure.entrySignal` 的判定隨 `WorldChamberBlockView` 變寬；研究稿二 2.6 的設計文件、M1.2、M5 §9.2、M7 E :527 等條款列入第 15 節。
21. [Ctl-fix1-17]：配方書：隱藏的 recipe 進度（`data/quantumchamber/advancement/recipes/…`），拿到紫水晶碎片時解鎖合金、拿到合金時解鎖艙門與 Controller（6.1.4、[D-39]）。
22. [Ctl-fix1-18]：README 已知限制補一條：多人伺服器上任何人都能拆走別人沒通電、閒置的艙（[Q27]，6.2）。
23. [Ctl-fix1-19]：M6 same-seed 取樣是否涵蓋艙體（研究稿二未核），列為 plan Step 0 盤點項（6.1.9、第 13 節）。
24. [Ctl-fix1-20]：永久封存原艙的轉換採「M7 v1.6 D 的解除步驟（停用＋斷電）完成之後就轉」：轉換條件加「或 presence COLLAPSE、`permanentlySealedOnly` 而且 OFF」；理由是 [Q23]「已經用基岩蓋好的舊艙要轉換成合金」沒有排除封存的艙。封存期間（未解除）維持原本的外殼，列第 14 節已知行為（6.1.5、[D-33]、V25）。起草者核對：轉換不寫權威檔、不碰門與 Controller；HOME 核對（`checkRoot`）與 Dead Chamber 判定只看 registry 與結構，結構判定接受合金，所以結果不變；永久封存列的座標門權威只管門，不受影響（B.16）。
25. [Ctl-fix1-21]：完成定義 (a) 用「…生存模式取得材料、蓋出並拆除一座艙（合金外殼、門板、Controller；第 21～23 題追加）」，以 note 為準（11.3）。
26. [Q28] 的落實（使用者裁示，C.7）：合金加 `strip` 屬性，只有 Controller 左右兩格是燈條；寫入時機比照 `panel`；掉落永遠是一般合金；光照見 [D-41]（[D-35]、5.4、5.5、6.1.2、6.1.5、6.1.6、第 13、15 節、V18、V24～V27、V31）。
27. [Q29] 的落實（使用者裁示，C.8）：投影與原艙共用同一種合金，不做投影變體（5.5、6.1.6、第 14 節）。
28. [Ctl-fix1-22]：放置被拒新增 `m9.place_refused`；挖掘被拒原本採用重用 `maintenance.dismantle_not_returned`，條件是那句說得通；起草者核對後改為新增 `m9.mine_refused`（B.17、[D-40]）。
29. [Ctl-fix1-23]～[Ctl-fix1-25]：H06 不加「用 M8 build 開 M9 存檔」的檢查，README 的降版表寫明推論、未驗證、請先備份（7.5、第 12 節）；創造物品欄紅石分頁、金屬類聲音採用（[Ctl-fix1-24]，6.1.2）；M9 note 的補錄由 controller 做（[Ctl-fix1-25]）；note 已收錄第 25～29 題（第十次、第十一次），本文第 0 節改以 note 為唯一來源（A.35）。
A.30～A.35 的決定原文在 M9 note「最新」節的「spec fix1、fix2 與審查」小節（「fix2（v1.2，1299 行），controller 交給起草者的決定（不是使用者裁示）」那一點），下面照錄；本文與 note 不一致時**以 note 為準**（v1.2 規格席 S2-M1）。同一小節也記下 controller 已採用起草者的 [D-42]、[D-43]、[D-44] 與 [Ctl-fix2-4] 的後果（B.20～B.22、A.33）。
30. [Ctl-fix2-1]，note 原文：「T-I1：接管寫入確認之後，READY 之前一律做一次 checkpoint。」本文以「（本艙, 宇宙）接管後還沒 checkpoint」的記憶體記號落實（[D-42]）；記號跟著投影而不是 session、兩個呼叫端共用，是起草者的擴充，controller 已採用（B.20）；v1.3 依 v1.2 技術席 T2-I1，記號在接管寫入 WRITTEN 或 WRITE_FAILED 時都設。V14 (5)、V23 (1)～(5) 斷言 READY 之前有 checkpoint，含修復寫 0 格、跨趟與 WRITE_FAILED 之後重試的子情境。
31. [Ctl-fix2-2]，note 原文：「T-M2：三種旅程的永久封存解除之後都轉成合金（見上方外殼轉換那一點）。」（那一點寫「條件是「只剩已確認的永久封存列、OFF」，presence 是 COLLAPSE 或 BUSY 都算」。）v1.2 照這句寫成「`permanentlySealedOnly`、registry 的 power state OFF」；v1.3 依 controller 對 v1.2 窄審的交辦（技術席 T2-M1）改成與 `releasesPermanentSeal` 相同的即時條件（實際電位 LOW、已停用、`permanentlySealedOnly`），不讀 registry 記的、可能過期的 OFF。note 的「OFF」因此讀成實際斷電，不是 registry 記的 power state（起草者的讀法）；這只排除「解除還沒成立」的情況，與「解除之後都轉」相同。(4b) 不會在旅程進行中成立（6.1.5 的推演）。
32. [Ctl-fix2-3]，note 原文：「T-M4：投影艙與走廊上的攻擊不送「斷電並等旅程結束後才挖得動」。」coordinator 交辦時另說明「給一句說得通的提示或不送，由起草者定」；起草者選新增 `m9.mine_refused_projection`（[D-44]），controller 已採用（B.22）。
33. [Ctl-fix2-4]，note 原文：「S-M6：「非原版維度不能放置」對所有遊戲模式都成立，含創造模式；1.2 補上未登記的方塊也挖得動。」後果（創造模式也不能在宇宙或走廊放門板與 Controller，拿掉 M8 以前有的能力）由 controller 判斷不屬於要問使用者的五類，在回報時告知使用者（note 同一小節）。
34. [Ctl-fix2-5]，note 原文：「S-M7：client 端與 server 端的挖掘閘門要一致，並補一項能抓到 client 端錯誤的驗收。」起草者核了 Fabric 的實際行為（6.1.7 第 4 點），規定 client 分支對非創造模式一律 PASS（[D-43]，controller 已採用），以 V32（JUnit）與 H08（真 client）驗。
35. [Ctl-fix2-6]，note 原文：「S-M1、S-M2：11.3 逐字節錄本檔「沿用 M8 的常駐規則」⑥；[Qn] 範圍改成 1～29。」落實：11.3 改成節錄並逐字等於 note ⑥ 目前的字句，刪掉過時的句子；開頭、第 0 節與 A.29 的 `[Qn]` 範圍改成 1～29。

**B. 起草者的讀法與提案（審查與 controller 確認後才採用）：**
1. （v1.0 的讀法，已由使用者裁示取代，見 C.3）
2. （v1.0 的讀法，已由使用者裁示取代，見 C.2）
3. **回家門「仍看得出不同」**（[Q5]）在 [Q13]「走廊不拼」之後讀成：走廊的回家門維持既有的青色單格面板；只有原艙與投影艙的門拼十字。研究稿的「回家門青色版大圖」屬 [Q13] 未選的選項。
4. **「門板中心發出光照」**（[Q7]）與「關著且已拼好的門給中等亮度」（[Q14] 題目）合併讀成：只有十字上的 9 格發光（[D-19]）。
5. **「存檔不能再用 M8 版開」**收窄成 7.5 的表（[D-10]）：沒有接管過、熱 journal 沒有逾時結案列的 M9 存檔，推論仍可用 M8 開（外觀退回；未驗證）。
6. （v1.0 的「逾時後門開著仍上鎖」改為直接落實 [Q9] 原文與 M7 v1.6 A 事件 1，`S7:425`，不再是讀法；規格席 M-1。）
7. **燈條的位置**（[D-20]）：[Q14] 題目寫「畫在控制器方塊自己的正面」；v1.0 追加的內側面看不到，刪除；底面要不要畫在截圖時決定（技術席 M-3）。
8. **等待提示的時點與對象**（[D-6]、[D-28]）：段開始滿 10 秒才送、只送艙內參與者、門交還期間不送；HOME 列同樣。
9. **出發被拒只提示 5 類**（[D-7]）；同一 tick 的競態不提示。
10. 研究稿與程式不一致之處：研究稿寫 `ChamberControllerBlock.java:47-49` 只有 `facing`，程式相符；研究稿未提到 `refreshNow` 事後核對（`ChamberPowerCoordinator.java:128-131`）會因燈號寫入而失效，本文以 [D-17] 處理；研究稿未提到 `OriginDoors.homeSessionAt` 依座標取第一筆、接管後可能取到舊艙的列，本文以 [D-12] 處理；研究稿未提到索引沒有移除入口、接管寫入未確認時會被判 `PROJECTION_CONFLICT`，本文以 [D-25] 處理；研究稿的「接管：不碰 T4 檔（推論）」經核對成立（4.3～4.5 不改 T4 檔）。研究稿 Q3-3 A 寫「照修復規則等人離開（`C/collapse/DestinationPreparer.java:166-168`）」，那幾行是 `project` 的方法說明；實際的等人規則在 `ProjectionWriter.write`（`:140-143`），只看要寫的格（[Q19] 已裁示照修復規則）。研究稿把「回家門青色版大圖」列在 [Q13] 的做法 (a) 之下，但使用者選的是「走廊不拼」，見 B.3。
11. **接管要等而不是封存**（[D-9]，規格席 M-8 第 1 點）：舊艙已拆除但旅程還在進行時，改成技術等待、5 分鐘後取消這趟；原本的行為是永久封存（M5 :554）。[Q18] 的選項說明寫明「仍要等它結束，這段等待算在 5 分鐘上限內」，所以「等待」本身已有使用者裁示；「等不到就取消、不封存」是起草者的落實。
12. **計時不持久化**（[D-1]，M-8 第 2 點）：重啟就重新起算；「每 5 分鐘內重啟一次的伺服器不會逾時」是 [Q9]「超過 5 分鐘自動結束這趟」在重啟情境的縮小。
13. **永久封存仍佔住的 Dead Chamber 燈號是「旅程中」**（第 14 節，M-8 第 3 點）：這種情況下與 [Q5]「含 Dead Chamber 的外觀」不同。（v1.1 初版在這裡另列的「(a) 是否包含合金」已由 controller 定案，見 A.25。）
14. **三件交付列為完成門檻**（11.3，M-8 第 4 點）：M9 note ⑥只說它們「不算這四件事以外的工作」；起草者依 [Q3]「M9 合併 main 前」與「流程」節的外觀門檻，把它們列為 M9 完成的門檻。
15. **HOME 列提示的字句**：[Q24] 的題目寫「A 要通電而且完好」，但 PREPARE 以 `checkRoot(…, false)` 核對，不看 A 的電位（2.1）；`m9.home_wait.root` 的字句因此只說「確認原艙能不能回」，不說「通電」。
16. **永久封存原艙解除之後轉換的安全性核對**（A.24、A.31）：M7 v1.6 D 的解除不移除封存列，原艙的 presence 仍是 COLLAPSE（只剩舊列的封存，研究稿二 5.3）或 BUSY（有 HOME 列或一般門列的封存，v1.1 技術席 T-M2），所以轉換條件另加 (4b)，兩種 presence 都成立。核對（讀碼推論）：(1) 轉換在 `authorizedMutation` 內寫，不依賴保護是否已解除（解除的那一次刷新裡，`reconcile` 之前 power state 可能還不是 OFF）；(2) HOME 核對 `checkRoot` 看 registry、Controller 身分、enabled 與結構（`HomeEndpointAuthority.java:101-118`），結構判定接受合金，結果不變；(3) Dead Chamber 判定只看 registry（`:33-35`）；(4) 永久封存列的座標門權威（M7 v1.6 D）只管門，轉換不碰門；(5) 這座艙沒有能推進的旅程（`permanentlySealedOnly` 要求沒有 runtime、暫占、未確認寫入），所以不會和旅程的寫入交錯；(6) (4b) 用與解除相同的即時條件（v1.2 技術席 T2-M1），所以解除的那一次協調就在 `reconcile` 之前轉；同一次刷新接著跑的 `reconcile` 以同樣的條件解除，兩者不會不一致（同一個 server thread、同一個 tick，中間只寫外殼格）。registry 留著旅程開始之前的 OFF、而 A 仍啟用或有電時不轉。沒有發現不安全之處。
17. **生存挖掘被拒與放置被拒的提示**（[D-37]、[D-40]）：controller 採用放置被拒新增 `m9.place_refused`、挖掘被拒重用 `maintenance.dismantle_not_returned`，條件是那句說得通（[Ctl-fix1-22]）。起草者核對後判斷在「已斷電、同艙另一端有旅程」時說不通，改為新增 `m9.mine_refused`（[D-40]）。
18. **合金在創造物品欄的位置與聲音**（6.1.2）：放在紅石分頁、金屬類聲音（起草者的提案，controller 已採用，A.29）。
19. **燈條的寫入條件與光照**（[D-35]、[D-41]）：controller 的交辦是「寫入時機比照 panel（舊艙轉換、協調器刷新、投影寫入）」。原艙的燈條本文只在外殼轉換的條件下寫（presence NONE 或已解除的永久封存），不像 `panel` 那樣在旅程中也補寫，理由是旅程中不寫 A 的外殼格；燈條光照 7、不隨狀態變化。
20. **接管記號跟著投影、不跟著 session**（[D-42]，A.30 的落實；**controller 已採用（2026-12-10）**）：controller 的字面是「本次準備」；起草者把「一定 checkpoint」的義務綁在（本艙, 宇宙）上，蓋住「接管確認之後這趟在 checkpoint 之前結束，同一個 instance 裡本艙的下一趟（新 SID，可能走另一個呼叫端）再來、修復寫 0 格」的空窗（推論）。v1.3 依 v1.2 技術席 T2-I1，記號在接管寫入 WRITE_FAILED 時也設（同一個 SID 在收斂之後的重試不會再做接管寫入）。
21. **生存挖掘在開始挖時就由 server 拒絕**（[D-43]；**controller 已採用（2026-12-10）**）：原本只在挖完時（`BEFORE`）拒絕；起草者改成開始挖時（server 的 `AttackBlockCallback`）也判一次，讓玩家立刻看到原因，三種方塊一致。client 端照樣顯示裂痕（client 不知道電位與核對狀態），列第 14 節。
22. **投影艙與走廊挖不動的提示用新 key**（[D-44]，A.32 的落實；**controller 已採用（2026-12-10）**）：選新增 `m9.mine_refused_projection` 而不是不送；理由見 [D-44]。提示因此是 15 則。
23. **等待提示的時點**（2.5，v1.2 補明）：時點以段開始的 tick 為基準、每 200 ticks 一個；落在不擁有門的期間（READY 被拒的退避）就跳過、不補送。
24. **經 Controller 關門的人只收一則被拒提示**（3.3，v1.1 技術席 T-M5）：協調器記下同一 tick 實際送出的對象，`onUse` 只對不在其中的點擊者補送。

**C. v1.0 之後的使用者裁示（照錄選項說明原文；題目原文見 M9 note 或第 0 節）：**
1. [Q17]「照舊封存，說明要原位重建（建議）」：「這趟照現在的規則進入永久封存，不覆寫舊外殼；README 與伺服器的解除提示寫明「要原地重建，請用同一位置、同一朝向」。不新增結案原因，也不再多碰保護檔。」落實於 4.2、4.8、第 14 節。（取代 v1.0 第 17 節第 1 項。）
2. [Q18]「封存的舊紀錄不算（建議）」：「已確認的永久封存紀錄不算進行中；只要舊艙沒有其他還在跑的旅程，就可以接管。還在跑的旅程（例如有人在走廊或通道）仍要等它結束，這段等待算在 5 分鐘上限內。」落實於 4.2、[D-9]。（取代 v1.0 的 B.2。）
3. [Q19]「照修復規則（建議）」：「只有站在要修的外殼、Controller、門的格子上的人會讓接管等待；站在艙內的人不受影響，接管之後就能用這座投影艙回到新原艙。」落實於 4.3、4.4、V13、V23。（取代 v1.0 的 B.1。）
4. [Q24]「只加提示，不設上限（建議）」：「等待時在畫面下方提示在等什麼，並告訴你「關門可以取消」；不會自動取消，A 一恢復就照常回家。初步判斷不用為這一項改 M7 的保護檔（spec 會核實）。代價：A 若長時間確認不了，要玩家自己關門取消。」落實於 2.1、2.5、[D-28]、V07、H07；「不用改 M7 的保護檔」經讀碼核實成立（第 12 節）。（規格席 I-1 結案。）
5. [Q21]、[Q22]、[Q23]：見 1.5、6.1。
6. [Q25]「中等：鐵、黑曜石、紫水晶（建議）」、[Q26]「不擋合成，拿到材料時顯示（建議）」、[Q27]「接受，寫進已知限制（建議）」：選項說明原文見 0 節；落實於 6.1.4、6.2、[D-39]、V30、H08。
7. [Q28]「只做控制器兩側燈條（建議）」：「控制器左右各 1 格合金畫紫色燈條，其餘外殼是同一種合金。做法和門板拼十字一樣：伺服器把「這格是燈條」寫進方塊，舊艙轉換、投影修補時一起寫。每座艙只多 2 格，工作量小～中。」落實於 [D-35]、[D-41]、5.4、5.5、6.1.2、6.1.5、6.1.6、V24～V26。
8. [Q29]「和原艙同一種，合金本身畫得科幻（建議）」：「原艙與投影艙都用同一種合金，合金材質照概念圖的深色金屬加科幻細節來畫。最簡單；截圖確認時你要另一種樣子，可以再改。」落實於 5.5、6.1.6。

## 17. 待使用者裁示

**依 [R⑦] 規定要問、現在還不能問的事，由 plan 階段處理：**

1. **T4 檔 `HomeClosure.java` 的修改**（第 12 節，[D-4]）：一般門列的逾時取消要新增事件入口 `onPrepareTimedOut`、純決策 `prepareTimeout` 與 `notifyClosed` 的提示分支；其餘方法不改。HOME 列的等待提示不改任何 T4 檔（[D-28]）。[Q9] 選項說明已預告「plan 寫好後會再請你確認改法」。plan 審查清零之後、實作之前問使用者一次。若實作中發現 `HomeRootFence.java`、`HomeRootTickets.java` 或 T4 testmod 檔的前提不成立而需要修改（含 6.1 牽動的蓋艙 fixture），改之前先問。
2. **GameTest 的 CI 段**（[D-23]）：V04～V30 預估新增約 40～55 個 Windows GameTest（起草者粗估；v1.2 在 V23、V25、V27、V28 多了幾個子情境，plan 以實際案數重算），分散在 M5 段、default（含 `M1ChamberGameTests` 的轉換、挖掘、合成案）、Corridor、Passage、Entry、EntryTrip、ExploreDoor、ExploreTrip；另有 fixture 改用合金蓋艙的既有案（第 13 節）。M8 期間的 CI：M7 各段 123～396 秒、default GameTest 649～1412 秒（Windows default 步驟上限 45 分鐘；M8 note :239、:325、:417、:445、:446、:470、:522）。plan 估算後若任一 M7 段可能超過約 450 秒的回報線，或 default、M5 run 可能逼近 45 分鐘上限，先問是否加段或怎麼處理；問之前不加段、不放寬。
3. **原生列與 SelfTest**（[D-22]）：只新增一條 M5 collapse 鏈（V17）。若使任何原生 runner 的單份 SelfTest 超過使用者 2026-11-19 所選的上限（每次呼叫 1000 個負控、120 秒），或需要新增 CI job、分片，先問使用者。M8 結案時 `m7-home` 原生的負控是 826 個（86 列，AGENTS「目前接手入口」M8 段）。外殼轉換不寫權威檔、當機只留混合外殼（6.1.5），預計不需要原生鏈；plan 若認為需要，同樣先問。

（v1.1 初版的第 4 項「投影專用的合金變體」已由 [Q29] 裁示不做，刪除。截圖確認時若使用者改要另一種樣子，依 [R⑦] 改 spec 先問。）

## 勘誤（2026-12-10，plan 審查後；使用者第 36 題同意）

plan 的技術席審查（M9 SDD `plan/review-tech.md` 的 PT-I2）發現 V29 有一句和 6.1.8 矛盾。依 [R⑦]，改 spec 的驗收字句要問使用者；使用者 2026-12-10 選「同意這樣改（建議）」，選項說明：「防凋零複製物品的目的不變，檢查改成寫得出來、也真的在保護玩家的那一層；README 的已知限制多一句。」（題目與所選選項照錄於 M9 note「第十二次（plan 第 7 節；第二個對話）」第 36 題，未選選項的說明全文另存 M9 SDD `user-m9-ruling-q30-36-20261210.json`。）為了不讓既有行號位移，V29、第 12 節與第 14 節的本文不改；這三處與本節衝突時，以本節為準。

### E-1　V29 的凋零那一句

- V29 原文（11.1）的這一句：「以 `World.breakBlock(pos, true, 凋零)` 對受保護的外殼格：方塊仍在、沒有掉落物（研究稿二 4.3 的途徑）。」
- 矛盾：6.1.8 寫明 `breakBlock` 先掉落、後 `setBlockState`；本 mod 對艙格的保護只在 `setBlockState` 的 HEAD 注入（`mixin/WorldSetBlockStateMixin.java`，`quantumchamber$protectVolume`，`:28` 起），保護擋下時物品照掉。所以照原文直接呼叫 `breakBlock`，一定會掉出一份方塊，這一句寫不成（plan 技術席 PT-I2，讀碼）。真正擋住凋零的是 6.1.8 的另一層：凋零動手之前以 `minecraft:wither_immune` 判斷（javap，研究稿二 4.3）。
- 勘誤：V29（GT，default）改成下列斷言，防凋零與爆炸複製物品的目的不變：
  1. 三種方塊（合金、艙門、控制器）都在 `minecraft:wither_immune`、`minecraft:dragon_immune`、`minecraft:mineable/pickaxe`、`minecraft:needs_iron_tool` 中；
  2. 對三種方塊，凋零判斷可破壞方塊的方法回「不能破壞」（1.21 Yarn 的方法名與簽章由 plan T6 的 Step 0 核對；原版推論是 `WitherEntity.canDestroy(BlockState)`，未核）；
  3. 爆炸抗性 3,600,000；
  4. TNT 那一句不變：在已登記、有電的原艙旁引爆 TNT，外殼、艙門、控制器都在，沒有掉落物。
  - 不再斷言「直接呼叫 `World.breakBlock` 沒有掉落」。
- 新的已知限制（第 14 節「`/setblock … destroy`」那一點之後加一點）：**指令或其他 mod 直接呼叫 `World.breakBlock`（掉落）破壞受保護的艙格**時，方塊仍在，但會掉出一份（原版推論，6.1.8）；和管理員指令 `/setblock … destroy` 同一類。
- README（第 12 節 `README.md` 那一列的改動清單加一項）：已知限制多一句「指令或其他 mod 直接破壞（`breakBlock`）受保護的艙格時可能掉落」，比照 `/setblock … destroy`。
- 不變：6.1.2 的屬性表（含 `wither_immune`、`dragon_immune`、爆炸抗性）、6.1.8 的對策表、[D-31]、V31；不新增攔截 `breakBlock` 的 mixin（第 36 題未選的選項是「不改 spec，另加攔截點」）。

## 修訂（2026-12-11，使用者第 37～40 題）

使用者 2026-12-11 14:4x 貼出 `docs/MC量子盒子構造9×9×9 雙層裝甲＋紅石夾層.jpeg`（貼出時只在主 checkout 的 `docs/`；已於 `f2155f4` 複製進工作樹的 `docs/`）與一段設計說明，另說「走廊的牆壁也要同步更新外觀」。這些超出 v1.3 的 1.4（「依位置變化的外殼裝飾只做 Controller 左右兩格的燈條」「走廊…的外殼維持基岩」），依 [R⑦] 先問；controller 以 AskUserQuestion 四題提問（題目與選項由 controller 撰寫），使用者四題都選建議項。題目、選項、貼文與之後的原話存 M9 SDD `user-m9-ruling-q37-40-20261211.json`，M9 note「範圍裁示（2026-12-10）」節的「第十三次」照錄（兩者不一致時以 note 為準）。

本節與本文衝突時以本節為準；本文配合本節改過的句子列在檔頭的「v1.4 相對 v1.3 的修改（摘要）」。

### R-0　使用者裁示與貼文（照錄）

- `[Q37]`（9×9×9 結構）題目：「你的 9×9×9 設計（7×7×7 本體外面再包一層紅石夾層與一層裝甲）要怎麼處理？你貼的說明寫「完全不用改動既有的結構判定邏輯」，我照這個讀法給建議。」使用者選「維持 7×7×7，外層玩家自己蓋（建議）」，選項說明：「模組的結構判定、尺寸、舊存檔都不變；玩家在現版就能把 7×7×7 本體外包夾層與裝甲蓋成 9×9×9。代價：投影艙在平行宇宙只會出現 7×7×7 本體，玩家自己蓋的裝甲與紅石夾層不會跟過去。正式的 9×9×9「高階艙體」可以之後另開 milestone。」
- `[Q38]`（外殼裝飾）題目：「圖上的裝飾（艙內：地板十字光與中心、內壁紫光柱、機櫃格柵、天花板核心；正面：門框兩側直燈條與角落燈點）要不要做進 M9？做法都是換外殼合金方塊某一面的圖，不佔艙內空間、結構判定不變。」使用者選「全做（建議）」，選項說明：「合金加一個「裝飾」屬性，依位置只換朝艙內（正面的則是朝外）那一面的圖，投影艙也一起有；光條類的格像控制器燈條一樣發光。要改 spec（解除當時「只做控制器兩側燈條」的限制）並經審查，在 T6 之後、T7 截圖之前加一片程式任務。」
- `[Q39]`（能量柱）題目：「艙心的紫光能量柱（艙內正中央、離地 1～3 格高的那一直排）要怎麼做？只用粒子：沒有碰撞、不佔格，玩家可以穿過，多人返還不會卡住。」使用者選「旅程中與通道開時出現（建議）」，選項說明：「燈號是「旅程中」（含塌縮、忙碌、封存、返還）或「通道開」時，伺服器每隔幾 tick 在艙心放紫色粒子，平常不出現。沿用既有輝光粒子的做法，併進外殼裝飾那一片。」
- `[Q40]`（走廊牆壁）題目：「走廊的牆壁要怎麼更新外觀？目前走廊頁與走廊入口艙的牆都是基岩（spec 當時決定維持基岩）。」使用者選「改成合金，入口艙套艙的裝飾（建議）」，選項說明：「走廊頁與走廊入口艙的牆從基岩改成同一套科幻合金材質；入口艙也是 7×7×7，套用和艙相同的裝飾，走廊頁只換材質。走廊門維持單格面板。要改 spec 與走廊的既有測試；已經蓋好的舊走廊是否跟著換要實作時確認。」
- 未選選項的說明全文在上述 json；本節不重複。
- **貼文**（14:4x，使用者原話開頭「這是我設想的新結構」；本節只摘錄和第 38～40 題的做法有關的句子，全文在 json 的 `userPastedDesign`）：
  - 「中央完全淨空無柱體，玩家進出、擺放箱子與多人返還站位完全不受干擾；視覺靠內壁垂直紫光條、青色通風口與地板微光十字維持科幻氛圍。」
  - 「在 AdaptiveAlloyBlock 增加少數內側裝飾變體（例如地板中心、地板光線、內壁燈柱、機櫃格柵，共 5～6 種），在結構有效時由 ShellTargets 只對面向艙內的 6 個內壁／地板／天花板面套用對應模型」
  - 「天花板正中央 (3,6,3) 朝下做 1 格凹槽發光基座，地板正中央 (3,0,3) 做發光核心紋路；平常 IDLE 只亮微光，進入 ARMED／PASSAGE_READY 時才在艙心 (3,2..4,3) 生成無碰撞的垂直紫光粒子柱或短暫全息核心」
  - 「走廊的牆壁也要同步更新外觀」
- **14:5x 原話**：「9*9*9擬評估甚麼時候蓋，目前先完成到一個段落」。controller 的讀法（json `laterUserMessage`）：9×9×9 正式結構不放 M9，評估之後排哪個 milestone；眼前先把 M9 做到一個段落；第 38～40 題照排 M9。
- 貼文的座標有兩套：「內層：5×5×5 淨空艙室（x, y, z = 2..6）」是 9×9×9 的座標；「(3,6,3)」「(3,0,3)」「(3,2..4,3)」與 7×7×7 的 local 座標（`ChamberGeometry`，天花板 y=6、地板 y=0）一致。本節把後三者讀成 7×7×7 的 local 座標，這是 controller 的讀法；它和第 39 題題目的「艙內正中央、離地 1～3 格高」一致。

### R-1　範圍

本次加入 M9：
1. **外殼依位置裝飾**（[Q38]）：原艙、投影艙與走廊入口艙的外殼格，依位置把「朝艙內的那一面」（正面的裝飾則是「朝外的那一面」）換成裝飾圖：艙內 6 種（地板十字光、地板中心、內壁紫光柱、內壁青色通風口、內壁機櫃格柵、天花板核心），正面 2 種（門框兩側直燈條、門框燈點），加上 v1.3 已有的 Controller 兩側燈條。光條類的格發光（R-4）。第 38 題題目列了 5 種艙內裝飾；「青色通風口」出自貼文（「內壁垂直紫光條、青色通風口與地板微光十字」），併入是 controller 的讀法（貼文說「共 5～6 種」）。
2. **能量柱**（[Q39]）：Controller 燈號是 3（旅程中）或 4（通道開）時，伺服器在艙心 local (3, 2..4, 3) 放紫色粒子；不放任何方塊（R-8）。
3. **走廊改合金**（[Q40]）：走廊頁的外殼由基岩改成一般合金；走廊入口艙的外殼改成合金並套用和艙相同的裝飾（R-7）。

不變：7×7×7 的尺寸、形狀、門板與 Controller 位置；結構判定（外殼格仍是「基岩或合金，任何屬性」）；保護範圍；門板拼圖與燈號；走廊門（側門、回家門）與入口艙的門維持單格面板、不發光（[Q13]；controller 的決定（2026-12-11），R-16 第 12 點）；方塊 ID 不增加（裝飾是合金的方塊狀態，不是新方塊）。

不做（寫進 1.4）：
- 正式的 9×9×9 結構（[Q37] 所選說明；14:5x 原話）。
- 走廊頁的光柱、地板光線等裝飾（[Q40] 未選「改成合金，走廊也加光柱等裝飾」）。
- 艙內的中央實體柱、機台等佔格的裝飾方塊（[Q5] 未選、[Q39]「只用粒子」）；貼文的「天花板…朝下做 1 格凹槽」不做：第 38 題的做法是「換外殼合金方塊某一面的圖」，天花板核心只是一張圖。
- 裝飾的光照隨艙的狀態變化：貼文寫「平常 IDLE 只亮微光」，但第 38 題所選說明是「光條類的格像控制器燈條一樣發光」，燈條的光照固定、不隨狀態變（[D-41]）；本節的裝飾光照固定，隨燈號變化的只有能量柱（controller 的讀法）。
- 玩家放置帶裝飾的合金（沒有對應的物品；裝飾只由寫入者寫，R-5）。

### R-2　合金的方塊狀態：`deco` 與 `facing` 取代 `strip`（[D-45]）

**屬性**（`chamber/AdaptiveAlloyBlock.java`）：
- `DECO`＝原版 `IntProperty.of("deco", 0, 9)`，預設 0。0＝一般合金；1～9＝裝飾種類（R-3 的表）。
- `FACING`＝原版 `Properties.HORIZONTAL_FACING`（`DirectionProperty`，名稱 `facing`），預設 `north`。意義依種類而定（R-3）：
  - 正面類與內壁類（`deco` 1～3、6～8）：上色面在世界中的朝向；
  - 地板十字（`deco` 4）：線的方向（線沿 `facing` 的水平軸；上色面固定是上面）；
  - 一般合金、地板中心、天花板核心（`deco` 0、5、9）：固定 `north`，沒有意義，只為讓每格只有一個目標狀態。
- 移除 `STRIP`（`BooleanProperty strip`）。v1.3 的「燈條格 `strip=true`」由 `deco=1`（Controller 燈條）取代。
- 第 38 題所選說明寫「合金加一個「裝飾」屬性」；實際是兩個方塊狀態屬性（種類與朝向），原因見 [D-45]、[D-46]（R-16 第 18 點，待使用者知悉）。

**狀態數**：合金 2 → **40**（10×4）。bulkhead 520、Controller 24 不變；三種方塊合計 546 → **584**。

**與 `strip` 的關係：取代**（controller 的決定（2026-12-11），R-16 第 1 點）。理由：
- 燈條只是依位置裝飾的一種；同一件事只有一個屬性，`ShellTargets` 是唯一的目標表，`ProjectionWriter` 的逐格 `equals` 不必看兩個屬性的組合。
- 留著 `strip` 再加 `deco` 會有 80 個狀態，其中「`strip=true` 而 `deco≠0`」等組合沒有意義，blockstate 每個狀態都要對到一個 variant，守門與測試要處理不合法組合。
- M9 還沒出貨（T15 之前不出試玩版，plan [P-8]），沒有玩家存檔帶 `strip`。只有開發分支的測試世界有：讀入時不認得的 `strip` 被略過、讀成 `deco=0`、`facing=north`（javap 核過：`NbtHelper.toBlockState` offset 146 以 `StateManager.getProperty` 查屬性，offset 153 為 null 時跳到 173、不套用；`BlockState.CODEC` 的 MapCodec 不讀多出的 key，技術席 javap），下一次外殼轉換依 R-3 補上（轉換本來就冪等）。

**對 T1／T5 已完成的程式與測試的影響**（逐檔見 R-13）：
- production：`AdaptiveAlloyBlock`（屬性、預設、光照）、`ShellTargets`（`isStrip` → 裝飾表；`target` 與 `needsConversion` 多一個朝向參數；`needsConversion` 改成「基岩，或狀態不等於目標的合金」）、`ProjectionWriter.targets`（呼叫 `ShellTargets.target` 時傳 `frame.outwardFacing()`）；資源 `blockstates/adaptive_alloy.json`、`models/block/adaptive_alloy_strip.json`。
- 測試：`M9BlockStateResourceTest`（`alloyHasTwoStrips`、狀態總數 546、舊 NBT、variant 對應、`adaptive_alloy_strip` 的面、`lightRelations`）、`M9StructureJudgmentTest`（`alloyMapsToShellCellRegardlessOfStrip`、`stripTargetsAreTheTwoControllerNeighbours`）、`M9AppearanceWriteGuardTest`（`strip` 只由 `ShellTargets.target` 給出 → `deco` 只由它給出；只做這個精確替換，不擴充正則範圍）、testmod 的 `M5GameTestSupport`（`projectionTarget`、`projectionMismatches`、`withoutAppearance`、`stripCell`、`alloyTarget`、`expectedStripCells`、`shellMismatches`、`stripCells`、`revertShell`、`LEGACY_PLAIN`）、`M7HomePassageSupport.chamberSnapshot`、T5 的 default 5 案（含 INFO 寫入格數）與 M5 7 案、Corridor 2 案的斷言；T6 引用 `strip` 的測試與 `AdaptiveAlloyBlock`。
- 行為：v1.3 的「燈條格四個側面都畫、靠剔除只露出朝外那一面」改成「只有上色面畫裝飾圖」（R-3）；Controller 燈條的外觀不變（上色面就是朝外那一面）。

**原生類別**：`IntProperty` 與 `DirectionProperty` 都在 `propertyDomain` 接受的四種原生類別內（讀碼：`universe/Minecraft121RegistryLeafContracts.java:208-217`；Direction 另驗值型別的 source，`Direction` 是原版類別），符合 [D-16] 不用 mod enum 的原則。M6 canonicalizer JUnit 的 fixture 前提只關於 Controller（`Minecraft121SettingsCanonicalizerTest.java:1474-1486`），合金不在其中（推論，同 6.1.2）。

### R-3　位置表、上色面與四個朝向的換算（[D-46]）

座標一律是 7×7×7 的 local (x, y, z)（`chamber/ChamberGeometry.java`；z=0 是正面，interior 是 x、y、z 都在 1～5）。世界座標照 `ChamberGeometry.localToWorld`：local +x＝`r`＝`outward.rotateYCounterclockwise()`、local +z＝`outward.getOpposite()`（讀碼：`ChamberGeometry.java:19-27`；走廊入口艙用的 `ChamberSpaceCoordinates.block` 是同一個公式，`chamber/ChamberSpaceCoordinates.java:9-13`）。以 `o`＝`frame.outwardFacing()`。

**裝飾種類**（`deco` 的值；模型與材質名見 R-4）：

| deco | 名稱 | 位置類 | 上色面 | 發光（初值，R-4） |
| --- | --- | --- | --- | --- |
| 0 | 一般合金 | — | — | 0 |
| 1 | `strip`：Controller 兩側燈條（v1.3 的燈條格） | 正面 | 朝外 | 7 |
| 2 | `frame_strip`：門框兩側直燈條 | 正面 | 朝外 | 7 |
| 3 | `frame_dot`：門框燈點 | 正面 | 朝外 | 7 |
| 4 | `floor_cross`：地板十字光 | 地板 | 上 | 7 |
| 5 | `floor_core`：地板中心 | 地板 | 上 | 7 |
| 6 | `wall_pillar`：內壁紫光柱 | 內壁 | 朝艙內 | 7 |
| 7 | `wall_vent`：內壁青色通風口 | 內壁 | 朝艙內 | 0 |
| 8 | `wall_grille`：內壁機櫃格柵 | 內壁 | 朝艙內 | 0 |
| 9 | `ceiling_core`：天花板核心 | 天花板 | 下 | 7 |

**位置與 `facing`**（初版；controller 的決定（2026-12-11），R-16 第 2、3、4 點）：

| deco | 格（local） | 格數 | `facing` |
| --- | --- | --- | --- |
| 1 `strip` | (2,6,0)、(4,6,0) | 2 | `o` |
| 2 `frame_strip` | x∈{0,6}，y∈{2,3,4}，z=0 | 6 | `o` |
| 3 `frame_dot` | x∈{0,6}，y∈{1,5}，z=0 | 4 | `o` |
| 4 `floor_cross` | (3,0,z)，z∈{1,2,4,5} | 4 | `o`（線沿 local z） |
| 4 `floor_cross` | (x,0,3)，x∈{1,2,4,5} | 4 | `r`（線沿 local x） |
| 5 `floor_core` | (3,0,3) | 1 | `north`（固定） |
| 9 `ceiling_core` | (3,6,3) | 1 | `north`（固定） |
| 6 `wall_pillar` | 每面內壁 u∈{2,4}，y∈{2,3,4,5} | 8×3＝24 | 該面的朝內方向 |
| 7 `wall_vent` | 每面內壁 u∈{2,4}，y=1 | 2×3＝6 | 該面的朝內方向 |
| 8 `wall_grille` | 每面內壁 u=3，y∈{1,2} | 2×3＝6 | 該面的朝內方向 |
| 0 | 其餘外殼格 | 134 | `north`（固定） |

- 三面內壁與它們的「朝內方向」、沿牆座標 u：左壁 x=0（z、y 都在 1～5；u＝z；朝內＝`r`）；右壁 x=6（u＝z；朝內＝`r.getOpposite()`）；後壁 z=6（x、y 都在 1～5；u＝x；朝內＝`o`）。正面 z=0 的 x、y 1～5 是門板，不是內壁。
- 合計：裝飾格 58、一般合金 134，共 192（外殼格數，`ShellTargets.CELLS`）。發光的格 46（deco 1～6、9）。
- 每一格都在 `ShellTargets.isShell` 為真的範圍內（正面的 x=0／6 是邊、不是門板；地板與天花板的 x、z 1～5 不含 z=0 的正面邊；內壁都不在邊上）；58 格不重疊（技術席讀碼核過；T6A 的 JUnit 逐格驗）。
- **正面的對應**（controller 的決定（2026-12-11），R-16 第 2 點）：圖的「正面 9×9 立面」與主圖，門框兩側直燈條的兩端各有一個青色燈點，燈點和門的最上排、最下排同高，四個角是素面（讀圖，非程式）。對到 7×7×7（門在 x、y 1～5）：燈點在 x=0／6 的 y=1、5，直燈條在中間的 y=2～4，四角不裝飾。T7 截圖時再請使用者確認。
- **通風口的位置**（controller 的決定（2026-12-11），R-16 第 4 點）：內壁最下排、光柱的正下方。依據：貼文寫「內壁垂直紫光條、青色通風口」；圖上青色方塊在內壁最下排與地板靠牆處都有。
- **G01 改格位時的同步**：T7 依 R-4 最後一段改格位時，由 T7 的實作者改 `ShellTargets` 的表與測試端的表（`M9DecorationLayoutTest`、`M5GameTestSupport`）及 V24 的期望格數；controller 在 T7 的結案文件把本節的表同步成定稿（只改文件）。V18 不看格位，不受影響。

**上色面**：只有一個面畫裝飾圖，其他五面是一般合金的圖（`#base`），所以：
- 正面類（deco 1～3）：上色面＝朝外。x=0／6 的門框格是邊格，它的側面是艙外側牆、另一側是門框（開門時從門口看得到），都是 `#base`，不會露出燈條。Controller 燈條格的底面貼著最上排門板（開門時看得到），也是 `#base`。
- 內壁類（deco 6～8）：上色面朝 interior；艙外看得到的那一面是 `#base`。這就是「只換朝艙內那一面的圖」（[Q38] 選項說明）。
- 地板類（deco 4、5）：上色面是上面（朝 interior）；底面（艙懸空時從下面看得到）是 `#base`。
- 天花板（deco 9）：上色面是下面；頂面是 `#base`。
- 不變式（T6A 以 JUnit 對四個朝向逐格驗）：以「上色面的方向」從裝飾格走一步，艙內類（4～9）一定落在 interior，正面類（1～3）一定落在 7×7×7 之外。
- 「圖」只限上色面；**光照**不分面（R-4 最後、R-11）：發光的裝飾格朝外的 `#base` 面在夜裡也會比周圍亮。

**`facing` 與模型旋轉**：上色面在模型裡固定是 `north`（側面類）、`up`（地板類）或 `down`（天花板），blockstate 依 `facing` 以 `y` 旋轉（north 0、east 90、south 180、west 270），與 Controller 的 blockstate 同一個慣例（讀碼：`blockstates/chamber_controller.json`，facing=east 是 `y: 90`；Controller 的正面就是模型的 north 面）。
- 側面類：`facing` 就是上色面在世界中的朝向。
- `floor_cross`：模型的上面畫一條南北向的線；`y` 旋轉讓上面的圖跟著轉，所以 `facing` 決定線的方向：沿 local z 的那一臂取 `o`、沿 local x 的那一臂取 `r`，兩臂在中心接起來。javap 核過（技術席；修正輪 1 重看）：`BakedQuadFactory.bake` offset 8 讀 `isUvLocked`，只有 uvlock 為真才改 UV（offset 29 的 `uvLock`）；頂點由 `packVertexData` 依旋轉轉換，所以 `uvlock` 為假時頂面材質隨 `y` 旋轉。R-4 的替代對應仍保留為保險（T7 截圖若看到不同結果才用）。
- cullface 也跟著旋轉：javap 核過（技術席；修正輪 1 重看）：`JsonUnbakedModel.bake` offset 220-249 以 `Direction.transform(旋轉矩陣, cullFace)` 轉 cullface 再加進 quad。
- 對稱的圖（地板中心、天花板核心、一般合金）固定 `north`，讓每格只有一個目標狀態。

### R-4　資源與光照（[D-47]）

**blockstate** `blockstates/adaptive_alloy.json`（取代 v1.3 的 `strip=false`／`strip=true` 兩個 key）：
- `deco=0` → 隨機 variant 陣列 `adaptive_alloy_1`～`_N`（與 v1.3 相同；不旋轉；四個 `facing` 都對到它）。
- `deco=k,facing=f`（k＝1～9）→ 模型 `adaptive_alloy_<名稱k>`，`y` 依 `f`：north 0、east 90、south 180、west 270。
- 每個狀態恰好對到一個 variant（40 個狀態、37 個 key）。
- **預先允許的替代對應**（只限 `floor_cross`）：若 T7 截圖看到 `y` 旋轉沒有讓頂面的線跟著轉，改成 `deco=4,facing=north|south` → `adaptive_alloy_floor_cross`、`deco=4,facing=east|west` → `adaptive_alloy_floor_cross_ew`（新模型，頂面材質以 face 的 `"rotation": 90` 畫成東西向；不旋轉 variant）。這是本節允許的兩種對應之一，換用時只改 blockstate、加一個模型，走 T7 的門檻；不算改 spec（5.5 末段「增刪其他檔案或改對應先問」的例外，B.3 :620）。

**模型**（`models/block/`）：
- 新增三個模板（完整方塊，六個面都帶 cullface；`particle`＝`#base`）：`adaptive_alloy_face_template.json`（`north`＝`#deco`，其餘 `#base`）、`adaptive_alloy_floor_template.json`（`up`＝`#deco`）、`adaptive_alloy_ceiling_template.json`（`down`＝`#deco`）。
- 每種裝飾一個模型，parent 是對應的模板，`base`＝`quantumchamber:block/adaptive_alloy_1`、`deco`＝同名材質：
  - 側面模板：`adaptive_alloy_strip.json`（**既有檔，改寫**：原本四個側面都是 `#strip`，改成 parent 為 `adaptive_alloy_face_template`）、`adaptive_alloy_frame_strip.json`、`adaptive_alloy_frame_dot.json`、`adaptive_alloy_wall_pillar.json`、`adaptive_alloy_wall_vent.json`、`adaptive_alloy_wall_grille.json`；
  - 地板模板：`adaptive_alloy_floor_cross.json`、`adaptive_alloy_floor_core.json`；
  - 天花板模板：`adaptive_alloy_ceiling_core.json`。
- 不改：`adaptive_alloy_1`～`_N.json`、item 模型 `models/item/adaptive_alloy.json`（物品圖示是一般合金）。
- 裝飾模型的五個 `#base` 面固定用 `adaptive_alloy_1`，不像一般合金在 `_1`～`_N` 之間隨機，所以艙外看得到的那些面會排出規則的圖樣（技術席 T-M3；R-11）；T7 可改 `base` 的材質或畫法。

**材質**（`textures/block/`，16×16 PNG，Claude 依 `docs/mc量子盒構造1～4.png` 與 9×9×9 圖繪製；T6A 是暫定圖，T7 定稿）：
- 既有 `adaptive_alloy_strip.png`（橫向紫色燈條）不改名。
- 新增 8 張：`adaptive_alloy_frame_strip.png`（直向紫色燈條）、`adaptive_alloy_frame_dot.png`（青色燈點）、`adaptive_alloy_floor_cross.png`（南北向紫色光線，置中）、`adaptive_alloy_floor_core.png`（紫色光核）、`adaptive_alloy_wall_pillar.png`（直向紫色光柱）、`adaptive_alloy_wall_vent.png`（青色通風口）、`adaptive_alloy_wall_grille.png`（機櫃格柵）、`adaptive_alloy_ceiling_core.png`（天花板光核）。
- 底色與 `adaptive_alloy_1` 一致，裝飾以外的部分沿用合金的科幻細節（[Q29]）。

**光照**（`AdaptiveAlloyBlock.luminance` 依 `deco`；取代 5.4 表中合金的兩列；controller 的決定（2026-12-11），R-16 第 5 點）：

| `deco` | 光照（初值） |
| --- | --- |
| 0 一般合金 | 0 |
| 1 `strip`、2 `frame_strip`、3 `frame_dot`、4 `floor_cross`、5 `floor_core`、6 `wall_pillar`、9 `ceiling_core` | 7 |
| 7 `wall_vent`、8 `wall_grille` | 0（只靠明亮材質） |

- 「光條類的格像控制器燈條一樣發光」（[Q38] 選項說明）讀成：燈條、燈點、光線、光柱、光核都用 v1.3 燈條的 7（[D-41]）；通風口與格柵不是光條。貼文把地板十字寫成「地板微光十字」，初值仍是 7（controller 的讀法；R-16 第 19 點）；T7 截圖時光照值可調（5.6 的門檻），值域 0～15，不改屬性結構。
- 光照不看 `facing`。
- 光照不分面：方塊光照從方塊向所有相鄰的非不透光格擴散（原版推論），而且發光方塊不做環境光遮蔽、以平塗方式畫（javap 核過，技術席：`BlockModelRenderer.render` 對有光照的方塊不走 AO）；平塗取方塊自身光照，所以發光裝飾格的**每一面**都比周圍亮（推論）。結果：夜裡從艙外看得到側牆、後牆上一排排較亮的格（光柱的位置），懸空的艙從下面看得到地板十字的位置；艙外貼著外殼的空格也被照亮（R-11）。7 低於融化雪與冰的 12（5.4 的原版推論）。T7 的調整選項：降低光照；或改成亮色材質、光照 0（R-16 第 14 點）。

**檔名、對應與 texture 變數名**由本節固定；圖素、模型幾何細節、光照值在 5.6 的門檻內可調；**同一種裝飾、同一類面（正面／內壁／地板／天花板）之內移動格位或增減格數**，屬 G01 可調的範圍（改 `ShellTargets` 的表與測試的期望，走 production 門檻；同步見 R-3 末點；controller 的決定（2026-12-11），R-16 第 3 點）；增減種類、改上色面的類別、改屬性結構，依 [R⑦] 先問。

client 的 render layer 不改（合金仍是不透光完整方塊，預設 layer）。

### R-5　寫入時機與條件（沿用 T5 的外殼轉換）

裝飾**不另立寫入路徑**：外殼轉換的目標由「合金＋燈條格 `strip=true`」換成 R-3 的表，誰在什麼條件下寫完全照 6.1.5、6.1.6（讀碼：`ShellTargets.convert` 是協調器原艙分支與投影分支共用的寫入，`ChamberPowerCoordinator.java:144-153`、`:216-220`；投影寫入的外殼目標經 `ShellTargets.target`，`collapse/ProjectionWriter.java:162-184`）。

- **`ShellTargets`**（唯一的目標表）：`target(Direction outward, int x, int y, int z)` 回 R-3 的狀態（`deco` 與 `facing`）；`needsConversion(BlockState current, Direction outward, int x, int y, int z)` 改成「目前是基岩，或是合金而狀態不等於目標」；其他照舊（只寫外殼格、不碰門板、Controller、interior、空氣與別的方塊，不補缺格；`authorizedMutation` 內以 `DoorPanels.FLAGS` 寫；冪等）。
- **原艙**（6.1.5）：條件 (1)～(4) 不變。新登記的艙在登記的同一次刷新寫好裝飾；閒置的舊艙（含 M8 以前的基岩艙、T5 時期只有燈條的合金艙）在 (4a) 或 (4b) 成立的刷新補上；旅程中不寫（A 的外殼照字面不變，第 15 節的外觀維護例外照舊）。
- **投影**（6.1.6）：`ProjectionWriter` 的外殼目標是 R-3 的表（第一次寫入直接帶裝飾；修復時 `needsWrite` 逐格 `equals`，裝飾格與目標不同就寫）；協調器投影分支的條件不變（已核實或 Dead、bounds 已載入、結構有效、COMPLETE），也寫到 R-3 的表。兩條路徑都朝同一個目標寫，誰先寫結果都相同（6.1.6 的推論照舊）。
- **checkpoint 次數**：不增加。舊投影（基岩，或 T5 時期只有燈條的合金）在下一次修復時**至多**多一次 checkpoint（與 6.1.6 相同的一次，裝飾併在同一次修復寫入裡）；協調器先補好時修復寫 0 格、不多做。接管（第 4 節）走修復，同樣寫成裝飾後的目標，[D-42] 的「接管後一定 checkpoint」不變。
- **寫入格數**：基岩的舊艙一次寫 192 格（同 v1.3）；以一般合金新蓋的艙登記時寫 58 格；T5 時期只有燈條的合金艙或投影也是 58 格（推論：讀檔時 `strip` 被略過，192 格都是 `deco=0`，與目標不同的正是 58 個裝飾格）。
- **走廊入口艙**：見 R-7；它的寫入者是走廊幾何，不經協調器。
- **不寫裝飾的情況**（照 6.1.5、6.1.6）：未登記的艙（玩家用合金新蓋的艙在登記之前沒有裝飾，就像 v1.3 沒有燈條）、結構不完整、永久封存還沒解除、旅程中的原艙、沒載入的投影、索引退化或 PENDING 的投影。
- **已拆除原艙留下的外殼**：拆除不改外殼，所以留下的合金保留裝飾的狀態（照樣發光），直到有人挖掉或原地重建登記之後重新轉換（推論；R-11）。
- 不寫 registry、journal、ledger；當機留下「一部分有裝飾」的外殼仍是有效的艙，下一次轉換補完（同 6.1.5「當機與部分完成」）。

### R-6　與結構判定、保護、投影不變格的關係

- 結構判定：`WorldChamberBlockView.cellOf` 以 `isOf(ADAPTIVE_ALLOY)` 判外殼格，不看任何屬性（讀碼：`chamber/WorldChamberBlockView.java:26`），所以 `deco`、`facing` 的任何值都是外殼格；裝飾放錯位置或缺了，艙照樣有效。`HomeClosure.entrySignal` 等依賴這個判定的地方不變（6.1.3）。
- 保護：`ChamberProtectionService` 與投影保護索引只看幾何（7×7×7、投影不變量 cell 的位置），不看方塊狀態（讀碼，同 5.7）；裝飾不改保護範圍。
- 投影不變格：保護索引的不變量 cell 集合不變（位置）；`ProjectionWriter` 的逐格比對把 `deco`、`facing` 當成外殼目標的一部分（和 v1.3 的 `strip` 一樣），所以被改掉的裝飾格會在下一次修復補回。
- 比較器、燈號、門與量子膜：不看合金。

### R-7　走廊（[D-49]）

**寫法**：
- **走廊頁**：`CorridorGeometry.Builder.next` 的外殼（`corridor/CorridorGeometry.java:162-163`：`shell ? BEDROCK : AIR`）改成 `shell ? ModBlocks.ADAPTIVE_ALLOY.getDefaultState() : AIR`，也就是一般合金（`deco=0`、`facing=north`），不加任何裝飾（[Q40]「走廊頁只換材質」）。HOME 走廊裡改為牆的側門格（`mode.homeDoor()` 而不是 HOME 格時，沿用 `shell` 的狀態）同樣是一般合金。
- **走廊入口艙**：`SessionEntranceAllocator.cell`（`corridor/SessionEntranceAllocator.java:31-32`：外殼回基岩）改成回 `ShellTargets.target(frame.outwardFacing(), x, y, z)`。讀碼：這個分支只在 Controller (3,6,0)、門 (1～5,1～5,0)、連接開啟的 AIR 之外才走到，剩下的正好是 `ShellTargets.isShell` 為真的 192 格（`:22-33`；技術席讀碼核過），所以表可以直接套用。連接開啟時（LATERAL：左右壁 x=0／6 的 y、z 1～5；LEGACY：後壁 z=6 的 x、y 1～5）那些格是 AIR，上面的裝飾跟著不在（`CorridorPageManager.java:903-908`、`:1045-1047` 寫 AIR，讀碼）。正式旅程都是 LATERAL（讀碼：`superposition/SuperpositionSessionManager.java:1355` 以 `LATERAL_BUFF_MAINTAINED` 預留；技術席未核此行，修正輪 1 讀碼核過），LATERAL 的入口艙正面朝租約外（`CorridorGeometry.java:101-103`，入口 frame 的朝向是 `semantics.sourceFacing(view.outwardFacing())`，技術席讀碼），所以旅程中入口艙看得到的裝飾只有**地板、天花板與後壁**。
- 入口艙的門維持單格面板、`panel=0`、不發光；入口艙的 Controller `lamp` 恆為 0（協調器在走廊世界走 `settle(INVALID)`，`ChamberPowerCoordinator.java:105-108`，讀碼；技術席核過），所以入口艙沒有能量柱（R-8 的燈號條件；R-16 第 20 點，待使用者知悉）。
- 寫入方式不變：`CorridorPageManager.write` 以 flags 3 在 `authorizedMutation` 內寫（`:1812-1820`，讀碼）；每 tick 4096 格的預算不變（換方塊不改格數）。入口艙 46 格發光的合金會在走廊世界產生光照更新（推論；每趟建造一次）。

**已經蓋好的舊走廊**（controller 的決定（2026-12-11），R-16 第 9 點：不轉）：
- 走廊頁是每趟旅程建造、結束清空：`Space.queueBuilds` 只為 pending 的新實例排建造，「沿用的實例不重建」（`CorridorPageManager.java:2181-2184`，讀碼）；有幾何的釋放都先 `clear` 把租約範圍清成 AIR 才歸還 slot（技術席讀碼核過：`:1174`、`:1457`、`:1617`、`:1829`、`:1863`、`:1915`；沒經 `clear` 的路徑都在建造之前）；開服恢復只還原租約與保護、不重寫方塊（`restoreSpace`，`:142-155`）。所以旅程之間走廊世界裡沒有留下來的走廊頁。T6A Step 0 仍以 T6 結案的 HEAD 重核一次，不成立就停下改 spec。
- 唯一會看到舊材質的情況：升級時正好有一趟進行中的旅程（存檔停在 ARMING、SUPERPOSITION 或 RETURNING），它已建好的走廊頁與入口艙維持基岩到這趟結束清空；這趟換頁時新建的頁是合金，所以會短暫混合。不另寫轉換：走廊不經協調器、轉換要在租約保護內另開寫入路徑，換來的只是一趟旅程的外觀（R-11 已知限制）。

**和保護、T6 挖掘的關係**：
- 保護不變：走廊的租約範圍由 `ChamberProtectionService` 的附加 guard 保護（`corridor/SessionSpaceProtection.java:17`，讀碼），不看材質；創造模式的破壞照舊被擋。
- 生存挖掘（6.1.7，T6）：走廊世界不是原版維度，合金的 `calcBlockBreakingDelta` 回 0、`AttackBlockCallback` 回 FAIL 並送 `m9.mine_refused_projection`「投影艙與走廊的方塊挖不動。」。**行為變化**：v1.3 走廊牆是基岩，原版挖不動、沒有提示；改成合金之後，生存玩家每一次開始挖走廊牆都看到這則提示（符合 [D-44] 的字句「走廊的方塊挖不動」；controller 的決定（2026-12-11），R-16 第 15 點，已告知使用者）。
- 其餘和基岩相同或更嚴（讀碼 `registry/ModBlocks.java:39-48` 加 6.1.2 的 T6 設定；部分原版推論）：爆炸抗性 3,600,000、`allowsSpawning` 為假、活塞 `BLOCK`、凋零與終界龍免疫（T6 的 tag）、光照 0（走廊頁）、完整不透光方塊。
- 放置：走廊世界不能放合金（6.1.7），不影響走廊幾何的 `setBlockState`。

### R-8　能量柱（[D-48]）

**做法**（沿用 `chamber/ChamberGlowEmitter` 的做法：在 Controller 的排程刻、只查詢已載入的 chunk、原生非強制粒子、失敗只記 debug；controller 的決定（2026-12-11），R-16 第 6、7、8 點）：
- **新類別**：`chamber/ChamberColumnPattern`（純函式：給 frame 與 game time，回這一次的粒子樣本；粒子的顏色、scale、每格數量、位置與速度都由它決定；不讀世界）與 `chamber/ChamberColumnEmitter.emit(world, controllerPos)`（名稱由 plan 定）。**不改** `ChamberGlowEmitter.emit` 的行為與它的類別說明（「僅使用已發布原艙身分」）：既有的 M1 輝光測試前兩案直接呼叫 `ChamberGlowEmitter.emit` 並斷言恰 24 個封包（`M1ChamberGameTests.java:56-144`，讀碼），能量柱另開方法才不會改變它們。
- **呼叫點**：`ChamberControllerBlock.scheduledTick`，在既有的 `refreshState`、`scheduleRefresh`、`ChamberGlowEmitter.emit` 之後（`chamber/ChamberControllerBlock.java:152-160`，讀碼）。所以**頻率是每 20 ticks 一次**（`REFRESH_DELAY_TICKS`＝20，`:45`，讀碼），和既有輝光同一個節奏；燈號在同一次刷新剛寫好，能量柱看到的是最新的燈號。
  - 這個節奏被 Controller 的排程刻綁住（同一格、同一方塊的排程刻原版會去重，5.3 的原版推論），所以 G01 不能調頻率；要改頻率是改本節，依 [R⑦] 先問（controller 的決定（2026-12-11），R-16 第 7 點：第 39 題選項說明寫「每隔幾 tick」也寫「沿用既有輝光粒子的做法」，controller 取後者；已告知使用者，尚無回應）。
- **條件**（全部成立才放；任何一項不成立就什麼都不送）：
  1. server thread；Controller 所在 chunk 已載入（`getWorldChunk`，不載入）；block entity 是 `ChamberControllerBlockEntity`、沒有移除、世界與座標相符；方塊是 Controller 而且等於 block entity 的 cachedState（同 `ChamberGlowEmitter.java:28-35` 的檢查，讀碼）。
  2. Controller 的 `lamp` 是 3 或 4（讀方塊狀態；燈號與比較器一一對應，5.3）。**原艙與投影艙都適用**：不看 `instanceKind`、不讀 registry。Dead Chamber（5）、熄滅（0）、待機（1）、就緒（2）不放。走廊入口艙燈號恆為 0，不放。
  3. 粒子的每個位置所在的 chunk 已載入（不載入）。柱子離 Controller 只有約 3 格，通常和 Controller 在同一個或相鄰的 chunk；這一條是防守，測試只驗第 1 條的 Controller chunk（技術席 T-M5）。
- **位置**：frame＝(Controller 位置, 方塊的 `FACING`)；三格 local (3,2,3)、(3,3,3)、(3,4,3) 經 `ChamberGeometry.localToWorld` 換成世界座標，樣本的發射點落在這三格的方塊範圍內，也就是艙內正中央、地板上方 1～3 格（地板的上表面是 local y=1 的底）。這三格出自貼文的「艙心 (3,2..4,3)」（R-0 的讀法）。
- **粒子**：原版 `ParticleTypes.DUST`（`DustParticleEffect(Vector3f 紫色, scale)`；javap 核過（起草者）：建構子是 `(Vector3f, float)`）。**不用** `DUST_COLOR_TRANSITION` 與 `END_ROD`：M8 T12A 的 `M7ExploreTripGameTests.particles()` 以「這兩種、而且 count＞0」辨認投影艙出現的特效（`M7ExploreTripGameTests.java:1122-1134`，讀碼），旅程中一定有燈號 3 的艙，能量柱若用這兩種會被誤認。每次 `spawnParticles` 以 count=0（精確單粒子、offset 當速度，比照 `ChamberGlowEmitter`）送出，非強制（javap 核過（起草者）：9 參數的 `ServerWorld.spawnParticles` 以 force=false 呼叫 `sendToPlayerIfNearby`，非強制距離 32 格、強制 512 格）。
- **數量**：每次（每 20 ticks）每座艙**至多 12 個粒子**；這個上限是本節固定的網路預算，T7 只能在上限內調每格數量。每格數量、顏色、scale 的初值由實作定，T7 定稿。
- **看起來是否連續**（推論）：DUST 粒子在 client 的壽命是 `(int)(8 / (隨機×0.8＋0.2))` 再乘 scale（下限 1；javap 核過（起草者）：`client/particle/AbstractDustParticle.<init>` offset 86-125）。以這個公式算，scale 2 時約 75%、scale 1.5 時約 50% 的粒子壽命至少 20 ticks，所以柱子大致連續但會有閃爍；實際樣子以 T7 截圖（含連續性）確認。粒子速度會被乘上約 0.1 並加上隨機值（javap 的 offset 38-62 有 0.1 的乘數，隨機部分技術席讀），上升速度大致無法精確控制，柱子約一格寬、會稍微散開（技術席 T-M4）；T7 能調的主要是 scale（原版上限 4，技術席讀）與每格數量。
- **沒有碰撞、不佔格**：只送粒子封包，不寫任何方塊、不產生實體；艙內的方塊與實體不變，多人返還不受影響（[Q39] 題目）。
- **燈號 3 的範圍**（[Q39] 所選說明「含塌縮、忙碌、封存、返還」）：原艙 A6、A8（永久封存仍佔住）、投影艙 B5、B7、被接管中而結構完整的 B8；燈號 4：A7、B6。所以**永久封存而仍佔住的艙會一直有能量柱**，直到解除（原艙 A9 是燈號 0）（controller 的決定（2026-12-11），R-16 第 16 點，已告知使用者）。協調失敗時的保護也是燈號 3（A6 的「協調失敗的保護」，1.5.2），那時也會出現（推論；R-16 第 21 點）。
- **失敗隔離**：整個方法包在 try／catch，例外只記 debug（比照 `ChamberGlowEmitter.java:18-25`）；不影響協調、保護、返還與下一次排程。
- **網路與效能推估**（推論）：每座燈號 3／4、chunk 有在 tick 的艙，每 20 ticks 至多 12 個封包，只送給同一世界 32 格內的玩家；一個 DUST 粒子封包約數十位元組，所以每位附近的玩家每座艙約 1 KB/s 以下。既有輝光是每座有電的原艙每 20 ticks 24 個封包；能量柱只在旅程中與通道開時出現。CPU：排程刻本來就在跑，多讀一次方塊狀態與至多 3 個 chunk 查詢。沒有玩家在附近、chunk 不在 tick 的艙不跑（排程刻不執行）。
- **燈號過時**：燈號只在協調寫入；協調提早 return 的分支（例如 Controller 的供電鄰域未載入，`ChamberPowerCoordinator.java:55`）不更新燈號，能量柱會照舊一段時間，直到下一次完整協調（推論；R-11）。

### R-9　與 T6（生存取得）的互動

- **掉落**：合金的掉落表只掉物品（`minecraft:item`，沒有 `copy_state`；T6 草稿 `loot_table/blocks/adaptive_alloy.json`，讀檔），所以挖下裝飾格得到的是一般合金；放下是預設狀態 `deco=0`、`facing=north`（原版推論，同 6.1.2「燈條格也掉一般合金」）。
- **放置**：T6 的 `getPlacementState` 在原版維度回預設狀態（不依玩家朝向設 `facing`）；T6A 不改。玩家放不出裝飾。
- **生存挖掘**：判斷只看方塊種類、維度與 6.1.7 的定義，不看 `deco`、`facing`；可挖的原艙挖下裝飾格與一般格相同。挖掉之後補回的是一般合金，下一次符合條件的協調補上裝飾（同 v1.3 燈條格）。
- **走廊**：見 R-7（走廊牆改成合金之後，維度閘門與 `m9.mine_refused_projection` 也涵蓋走廊牆）。
- **T6 的測試**：T6 的測試與 `AdaptiveAlloyBlock` 引用 `strip`（T6 草稿中 9 個檔）。T6 照現在的草稿結案，T6A 把它們換成 `deco`、`facing`（controller 的決定（2026-12-11），R-16 第 11 點；R-13 的 T6 列）。

### R-10　驗收

**修改既有的 V 列**（取代 11.1 的對應句；其他句子不變）：
- **V18**：
  - 合金的狀態數 2 → 40（`deco` 0～9 × `facing` 四向），預設 `deco=0`、`facing=north`；三種方塊的狀態合計 584；
  - 每個狀態恰好對到一個 variant，對到 R-4 的對應：`deco=0` 的四個狀態都對到隨機 variant 陣列（不旋轉）；`deco=k`（1～9）對到 `adaptive_alloy_<名稱k>`、`y` 依 `facing`；`deco=4` 也接受 R-4 預先允許的替代對應（`facing` north／south 對到 `adaptive_alloy_floor_cross`、east／west 對到 `adaptive_alloy_floor_cross_ew`，不旋轉），二者擇一，blockstate 是哪一種就驗哪一種；
  - 三個模板只有上色面是 `#deco`、其餘五面 `#base`、六面都帶 cullface；9 個裝飾模型（與替代對應時的 `adaptive_alloy_floor_cross_ew`）的 parent 與 `deco` 材質照 R-4；
  - 沒有新屬性的舊合金 NBT 兩條解碼路徑都讀成 `deco=0`、`facing=north`；**帶 `strip`（`true` 或 `false`）的合金 NBT 兩條路徑也都讀成 `deco=0`、`facing=north`**（硬斷言；依據見 R-2 的 javap）。
  - （取代「合金 2 個（`strip`）；`strip=false` 對到隨機 variant 陣列、`strip=true` 對到 `adaptive_alloy_strip`」。）
- **V24**：取代「燈條格的位置公式…」那一句：裝飾表（R-3）：四個朝向，192 個外殼格每一格的 `deco`、`facing` 等於 R-3（測試端獨立寫出表）；各種類的格數（2、6、4、8、1、24、6、6、1、134）；不變式「從裝飾格沿上色面走一步：艙內類落在 interior、正面類落在 7×7×7 之外」逐格成立；`floor_cross` 兩臂的 `facing` 分別是 `o` 與 `r`；`WorldChamberBlockView.cellAt` 對 40 個合金狀態都回 `ChamberCell.BEDROCK`。
- **V25**：「燈條格恰兩格 `strip=true`、其餘 `strip=false`」→「外殼 192 格逐格等於 R-3 的表」；「以一般合金蓋的艙登記之後燈條格改成 `strip=true`」→「登記之後 58 個裝飾格寫好、134 格仍是一般合金，轉換的 INFO 記寫入 58 格」；「旅程中…燈條也不補」→「裝飾也不補」（以 fixture 把一個裝飾格改成 `deco=0` 驗）；混合外殼的下一次刷新另驗「`facing` 被改掉的裝飾格補回」。其他句子不變。
- **V26**：「燈條格恰兩格 `strip=true`」→「外殼逐格等於 R-3 的表」；「燈條格被改成一般合金時下一次修復補回」→「裝飾格被改成一般合金或 `facing` 被改掉時，下一次修復補回」；舊基岩投影在暫停協調器時的修復寫入格數 192＋25 不變；另加「T5 時期的投影（192 格都是一般合金）在暫停協調器時，修復恰寫 58 格、checkpoint 恰一次，之後再修復寫 0 格」。
- **V27**：「燈條格掉的是一般合金，放下是 `strip=false`」→「裝飾格（例如內壁光柱）掉的是一般合金，放下是 `deco=0`、`facing=north`」。
- **V31**：合金的 luminance 依 `deco` 照 R-4 的表（T6A 只斷言「發光的種類 >0、不發光的種類 =0」，精確值在 T7 之後，plan [P-5]）。
- **V05、V19、V23**：句中的「`strip`」改成「合金的 `deco`、`facing`」（快照忽略的屬性、暫停接點涵蓋的外觀維護、M9 build 寫的目標）。
- **V17**：「燈條格恰兩格 `strip=true`」→「外殼逐格等於 R-3 的表」。

**新增**：

| ID | 平台／位置 | 斷言 |
| --- | --- | --- |
| V33 | JUnit；GT（default：`M1ChamberGameTests`；M5 段：`M5UniversePassageGameTests` 或 `M5UniverseProjectionGameTests`） | 能量柱（[Q39]、[D-48]）。JUnit：`ChamberColumnPattern` 的每個樣本落在 local (3,2..4,3) 三格的方塊範圍內（四個朝向）、每次至多 12 個、粒子類型是 `DUST` 而且顏色偏紫（藍、紅分量都大於綠）、不是 `DUST_COLOR_TRANSITION` 或 `END_ROD`。default：原艙燈號 3（走廊中）時，排程刻送出的 `DUST` 封包至少一個、全部在三格範圍內、count=0；**以 `M7ExploreTripGameTests.particles()` 的同一條件（`DUST_COLOR_TRANSITION` 或 `END_ROD`、而且 count＞0）過濾這些封包，結果是空集合**；燈號 0、1、2 時沒有；Controller 的 chunk 未載入時不送也不載入那個 chunk；32 格外的觀察者收不到；送出前後艙內 125 格方塊與艙內實體不變。M5：原艙燈號 4（通道開）時有；投影艙燈號 3 與 4 時有；Dead Chamber（燈號 5）沒有。 |
| V34 | JUnit；GT（default：`M2CorridorGameTests`） | 走廊（[Q40]、[D-49]）。JUnit：`CorridorGeometry.Builder` 只列合法組合（LEGACY 模式 × 兩種語意；`HOME_ONLY`、`HOME_WITH_CANDIDATES` × LATERAL；HOME 模式配 LEGACY 語意會丟例外，`CorridorGeometry.java:149`），每種組合四個朝向：走廊頁每一格外殼是 `ADAPTIVE_ALLOY` 的預設狀態（`deco=0`、`facing=north`），入口艙的每個外殼格等於 `ShellTargets.target(入口 frame 的朝向, x, y, z)`，HOME 走廊改為牆的側門格是一般合金；任何輸出都沒有基岩。GT：真的 TrustedSpace 建好之後，走廊頁的外殼是一般合金、入口艙的外殼等於表；連接開啟之後入口艙左右壁的 25×2 格是 AIR（照舊）；生存玩家開始挖走廊牆：`AttackBlockCallback` 回 FAIL、恰一則 `m9.mine_refused_projection`、方塊不變。 |

**人工 smoke 與截圖**（11.2）：
- H05 加：艙內（白天、夜晚）的地板十字與中心、內壁光柱、通風口、格柵、天花板核心；正面的門框直燈條與燈點；從艙外看側牆與後牆（沒有艙內的裝飾圖；夜裡記下光柱位置的格是否比較亮，R-11）；開門時從門口看門框（沒有露出燈條）；旅程中與通道開時的能量柱（記下是否連續）；走廊的合金牆與入口艙的裝飾。
- H06 加：M8 存檔的舊艙轉換之後裝飾出現；旅程中的投影艙在修復之後裝飾出現。
- H08 加：挖下一個裝飾格（例如內壁光柱）掉一般合金，放下沒有裝飾。
- 新增 **H09（選做一次）**：在 7×7×7 外面包一層紅石夾層與一層裝甲（9×9×9），正面留出門口與 Controller，照常出發、回家。預期：結構判定、出發與回家都照常；投影艙只有 7×7×7；外層的紅石不因外殼轉換而觸發。驗證 [Q37] 所選說明「玩家在現版就能…蓋成 9×9×9」。選做：做了記結果，沒做記「未做」，不擋完成定義 (c)（controller 的決定（2026-12-11），R-16 的 N-1）。
- G01（5.6）的截圖集合加：艙內四面與地板、天花板（白天、夜晚）；正面門框直燈條與燈點（白天、夜晚）；側牆外側（白天、夜晚：確認沒有露出艙內的圖，記下發光格的亮度）；開門時的門框；能量柱（燈號 3、4；夜晚一張；連拍或錄影幾秒看連續性）；投影艙的裝飾；走廊頁的合金牆、走廊入口艙的裝飾。

**完成定義 (a) 的自動證明**加 V33、V34（「新外觀」）；人工證明不變（H05 已涵蓋）。

**流程**：各片的驗證門檻依使用者 2026-12-11 的輕量裁示（M9 note「使用者裁示：輕量驗證與開發節奏（2026-12-11 16:4x）」節）；本文 11.3 末段「各片的門檻依 M9 note「流程」節：production 改動走具名 RED→GREEN、plan 列出的 mutation、focused、Windows 本機完整回歸…」那一點由該裁示取代。本節的驗收都是行為測試（JUnit 與 GameTest），不新增原始碼正則守門；既有的 `M9AppearanceWriteGuardTest` 只把 `STRIP` 精確替換成 `DECO`（R-13）。完成定義與本節的功能、玩家可見驗收內容不變。

### R-11　已知限制（補進第 14 節）

- **[Q37] 9×9×9**：M9 的艙仍是 7×7×7。玩家可以在外面自己蓋紅石夾層與裝甲，但：投影艙在平行宇宙只出現 7×7×7 本體，夾層與裝甲不會跟過去（[Q37] 所選說明）；保護只涵蓋 7×7×7，外層任何人都能拆、爆炸會炸到（M9 不做權限，6.2）；外層要在正面留出門口與 Controller（否則門開了出不去、點不到 Controller）；外殼轉換與裝飾寫入不通知鄰格（`DoorPanels.FLAGS`），貼著外殼的紅石不會被觸發（同 V25 的 observer 斷言）；發光的裝飾也會照亮夾層。正式的 9×9×9「高階艙體」不在 M9。
- **光照外漏與外牆的亮格**：發光的裝飾格（46 格）照亮艙外貼著外殼的空格（例如側牆外面、懸空艙的地板下面），艙附近較亮、敵對生物較少（原版推論）；發光方塊平塗、每一面都亮，夜裡從艙外看得到側牆、後牆上一排排較亮的格，懸空的艙從下面看得到地板十字的位置（推論，依據見 R-4）。7 不會融化雪與冰。T7 可以降低光照，或改成亮色材質、光照 0。
- **裝飾格朝外的面**：五個 `#base` 面固定是 `adaptive_alloy_1`，不像一般合金隨機變化，外牆上裝飾格的位置會排出規則的圖樣（R-4）。
- **能量柱**：每 20 ticks 一次，被 Controller 的排程刻綁住，G01 不能改頻率（要改頻率是改 spec）；粒子壽命有長有短，柱子大致連續但會閃爍、約一格寬；燈號 3 包含永久封存仍佔住的艙與協調失敗的保護，所以那種艙會一直有能量柱；只送給 32 格內的玩家，尊重玩家的粒子設定（原版推論）；燈號在協調提早 return 時可能暫時過時，能量柱跟著過時；走廊入口艙沒有能量柱。
- **裝飾的寫入時機**：同 6.1.5、6.1.6 的外殼轉換：未登記的艙沒有裝飾；旅程中的原艙不補；沒再去過的投影沒有；永久封存還沒解除的原艙維持原本的外殼。
- **已拆除原艙留下的外殼**保留裝飾與光照，直到被挖掉或原地重建後重新轉換。
- **玩家放不出帶裝飾的合金**：挖下裝飾格得到一般合金。
- **走廊**：升級當下有一趟進行中的旅程時，那一趟已建好的走廊頁與入口艙維持基岩到旅程結束，換頁時新建的頁是合金，會短暫混合；之後的旅程都是合金。走廊頁沒有裝飾（[Q40]）；入口艙在旅程中看得到的裝飾只有地板、天花板、後壁。生存玩家挖走廊牆會看到「投影艙與走廊的方塊挖不動。」（v1.3 走廊是基岩、沒有提示）。
- 取代第 14 節的兩點：「外殼轉換」那一點的「走廊外殼維持基岩」刪除；「燈條」那一點改成「**裝飾**：只在 R-3 的位置；未登記的艙在登記之前沒有裝飾；旅程中不補；裝飾不隨艙的狀態變化（能量柱除外，R-8）」。

### R-12　修改範圍（補進第 12 節）

| 檔（`src/main/java/dev/quantumchamber/` 底下，資源另註） | 預計 | T4 檔 | 理由 |
| --- | --- | --- | --- |
| `chamber/AdaptiveAlloyBlock.java` | 要改 | 否 | `DECO`、`FACING` 取代 `STRIP`；預設；光照表（R-2、R-4）。 |
| `chamber/ShellTargets.java` | 要改 | 否 | R-3 的表、`target(Direction, x, y, z)`、`needsConversion(BlockState, Direction, x, y, z)` 比整個狀態（R-5）。 |
| `collapse/ProjectionWriter.java` | 要改 | 否 | 外殼目標傳朝向（R-5）。 |
| `corridor/CorridorGeometry.java`、`corridor/SessionEntranceAllocator.java` | **要改**（v1.3 是「不改」） | 否 | 走廊頁一般合金、入口艙用 `ShellTargets.target`（R-7）。`chamber/ChamberProtectionService.java` 仍不改。 |
| 新 `chamber/ChamberColumnPattern.java`、`chamber/ChamberColumnEmitter.java`（名稱由 plan 定）、`chamber/ChamberControllerBlock.java`（`scheduledTick` 加一行呼叫） | 要改 | 否 | 能量柱（R-8）。`ChamberGlowEmitter.java` 不改。 |
| 資源：`blockstates/adaptive_alloy.json`；`models/block/adaptive_alloy_{face,floor,ceiling}_template.json`（新）、`adaptive_alloy_strip.json`（改寫）、`adaptive_alloy_{frame_strip,frame_dot,floor_cross,floor_core,wall_pillar,wall_vent,wall_grille,ceiling_core}.json`（新）；`textures/block/adaptive_alloy_{frame_strip,frame_dot,floor_cross,floor_core,wall_pillar,wall_vent,wall_grille,ceiling_core}.png`（新） | 要改 | 否 | R-4。 |

- `README.md`：補充第 12 節既有那一列（:1115）的改動清單，加：外殼依位置的裝飾、能量柱、走廊改合金，以及 R-11 的已知限制（含 [Q37]）。不另立一列。
- T4 檔（`HomeClosure` 等與 T4 testmod 檔）：預計不改。T4 testmod `M7HomeClosurePhases.java:717-726` 以基岩建 A，A 在 presence NONE 時被轉成帶裝飾的合金；T4 的斷言只看門、標記方塊、journal、registry（6.1.3、第 12 節的推論，T5 的 `m7-home-probe -DoorState ordinary` 13 列已實跑 PASS；轉成帶裝飾的合金之後是否仍過，未實跑）。實跑若因裝飾失敗，依使用者第 31 題停下先問。
- 不新增 CI 段、job 或分片；新 GameTest 只在 default 與 M5 run（plan 估計）。

### R-13　會失敗的既有測試（補進第 13 節）

只允許下列精確替換；其他依 [R⑦] 先問。行號以 HEAD `f2155f4` 為準（T6 結案之後由 T6A 重核）。

| 測試 | 失敗原因 | 處理與承接 |
| --- | --- | --- |
| T1／T5 的合金相關 JUnit（`M9BlockStateResourceTest`、`M9StructureJudgmentTest`、`M9AppearanceWriteGuardTest`） | `strip` 被 `deco`、`facing` 取代 | 改寫成 R-2～R-4 的斷言；方法改名（例如 `alloyHasTwoStrips` → `alloyHasFortyStates`、`stripTargetsAreTheTwoControllerNeighbours` → 移到新類別的裝飾表）。不刪任何非 `strip` 的斷言。`M9AppearanceWriteGuardTest` 是既有的原始碼守門，只把 `STRIP` 精確替換成 `DECO`，不擴充正則範圍，也不加 `facing` 的守門（使用者 2026-12-11 輕量裁示）。承接 V18、V24、V31。 |
| `M9BlockStateResourceTest.everyStateRoundTripsThroughNbtHelperAndCodec`（`src/test/java/dev/quantumchamber/chamber/M9BlockStateResourceTest.java:144-160`） | `:158` 斷言狀態總數 `520 + 24 + 2`；合金 40 個狀態之後是 584 | 精確替換：期望改成 `520 + 24 + 40`；`:144` 的說明「含非預設的 panel、lamp、strip」改成「含非預設的 panel、lamp、deco、facing」。其他斷言不變。承接 V18。 |
| testmod `M5GameTestSupport.projectionTarget`／`projectionMismatches`（`M5GameTestSupport.java:1071-1096`；第 13 節 :1134 那一列） | `projectionTarget` 的外殼格呼叫 `alloyTarget(x, y, z)`（燈條兩格） | 外殼格改成測試端獨立的 R-3 表（要 frame 的朝向）；`projectionMismatches` 照舊逐格 `equals`（Controller 只比方塊與 `FACING`）。承接 V26。 |
| testmod `M5GameTestSupport` 的外殼 helper 與 T5 的 default 5 案、M5 7 案、Corridor 2 案 | 目標從「燈條兩格」變成 R-3 的表 | 測試端獨立寫出 R-3 的表（不讀 `ShellTargets`，比照 T5 的做法）；「燈條恰兩格」改成「逐格等於表」；`withoutAppearance` 改成把合金的 `deco`、`facing` 設成預設。案名、案數不變。承接 V25、V26。 |
| T5 default 案的 INFO 格數：`M1ChamberGameTests.java:1724`（`m9_alloy_origin_gets_strips_on_registration`）、`:1773`（`m9_mixed_shell_valid_and_completed_next_refresh`） | `:1724` 斷言 INFO「寫入 2 格」：一般合金蓋的艙登記時改寫 58 格；`:1773` 斷言「寫入 `half.size()` 格」：fixture 另把一個裝飾格的 `facing` 改掉之後是 `half.size()＋1` | 精確替換：`:1724` 期望「寫入 58 格」；`:1773` 期望「寫入 `half.size() + 1` 格」（以 fixture 實際放回的基岩數加改掉的裝飾格數計）。承接 V25。 |
| T6 引用 `strip` 的斷言（T6 實際 commit；草稿例如 `m9_idle_origin_shell_drops_then_a0r` 的「燈條格掉一般合金、放下是 `strip=false`」） | `strip` 不在 | 精確替換：「裝飾格掉一般合金、放下是 `deco=0`、`facing=north`」；其他斷言不變。承接 V27。 |
| testmod `M7HomePassageSupport.chamberSnapshot`／`snapshotDiff`（第 13 節 :1135 那一列） | 正規化的合金屬性 | 精確替換：把合金的 `strip` 換成 `deco` 與 `facing`（只這兩個屬性、只合金）；Controller 的 `lamp`、bulkhead 的 `panel` 照舊。 |
| JUnit `M7HomeDoorLayoutTest`（`:127` 的基岩期望、`:290-304` 的 `canonical`、`requireCorridorAppearanceDefaults`）與 `M7ExploreDoorLayoutTest`（`:77`、`:90`、`:141` 的基岩期望、`:219-233` 的 `describe` 與 `requireCorridorAppearanceDefaults`） | 走廊輸出的外殼由基岩變成合金（入口艙帶裝飾），逐格期望與 digest 改變 | 逐格期望：走廊頁的外殼改成一般合金，入口艙的外殼改成 `ShellTargets.target(入口 frame 的朝向, x, y, z)`。digest：`canonical`／`describe` 把 `quantumchamber:adaptive_alloy`（任何 `deco`、`facing`）寫成 v1.3 的 `minecraft:bedrock{}` 字串，digest 期望值不變；位置與狀態另由上述逐格測試與 V34 的 JUnit 核對，所以略過不會藏住差異（比照第 13 節對 `panel=0`、`lamp=0` 的處理；controller 的決定（2026-12-11），R-16 第 17 點）。方法名不變，不必改 `m7-inventory.json`。承接 V34。 |
| testmod `M2CorridorGameTests` 的 9 處基岩斷言（`:285`、`:333`、`:2777`、`:2829`、`:3129`、`:3919`～`:3922`） | 走廊頁與入口艙的外殼改成合金 | 精確替換：`isOf(Blocks.BEDROCK)` → `isOf(ModBlocks.ADAPTIVE_ALLOY)`；`:2777` 的期望型別同樣改。語意（「有真地板」「孔保持封閉」「封端完整」「選到已建造的方塊」）不變。承接 V34。（取代第 13 節 :1150「M2 走廊的基岩斷言（走廊不改）」。） |
| testmod `M7ExploreTripGameTests.java:1122-1125` 的註解（「艙體輝光…目前只有 ORIGIN 艙發光」） | 能量柱也在投影艙出現 | 只改註解：補「能量柱用 `DUST`，不在辨認範圍」；`particles()` 的程式不改。承接 V33。 |
| `scripts/verification/README.md` 的 M9 T5 節（`stripCell`、`alloyTarget` 等 helper 名與案數） | helper 改名 | 同步。 |

不受影響（讀碼）：
- M5 collapse 的磁碟證據只比方塊名（`M5CollapseWindows.java:811`、`:1331`、`:1431`、`:1438` 比 `"quantumchamber:adaptive_alloy"`），不看屬性。
- M1 的三個輝光測試（`M1ChamberGameTests.java:56-176`）：前兩案直接呼叫 `ChamberGlowEmitter.emit`，斷言恰 24 個封包，能量柱不在其中；第三案 `scheduled_glow_obeys_original_cadence_off_and_native_observation_distance`（`:146-176`）靠排程刻，以 `glowPacketAt` 看本艙範圍（含 interior）內的封包，但整案的燈號只在 1（待機）與 0（斷電）之間，沒有能量柱（推論）。
- `JUnit MembraneStateTest.everyOpenAndMembraneWriteGoesThroughTheBulkheadGuards`（`:569-617`）守 `SessionEntranceAllocator`、`CorridorGeometry` 對預設狀態寫 `OPEN`、`HOME_MARKER` 的次數（`:612-615`）；本次只改外殼那一行，次數不變（推論；T6A 的 `gradlew.bat test` 確認）。
- `M6RandomProbePhases`、`m6-universe-probe.ps1` 的世界底層基岩照舊。

### R-14　取代與補充的既有條款（補進第 15 節）

| 條款 | 處置 |
| --- | --- |
| 本文 1.4「依位置變化的外殼裝飾只做 Controller 左右兩格的燈條（[Q28]…，[D-35]）；門框旁的燈條與角落燈點不做（[Q28] 未選）」 | 取代：依 [Q38] 做 R-3 的全部裝飾。[Q28] 是 [Q38] 之前的裁示，[Q38] 晚、範圍較大，以 [Q38] 為準。 |
| 本文 1.4、5.1、6.1.6、[D-38]、第 16 節 A.19（[Ctl-fix1-15]）「走廊（走廊頁與走廊入口艙）的外殼維持基岩」 | 取代：走廊頁一般合金、入口艙帶裝飾（[Q40]，R-7）。 |
| 本文 [D-18]、[D-31]、[D-33]、[D-35]、[D-41]、7.3 的 `strip` | 由 [D-45]～[D-47] 與 R-2 取代；燈條仍在（`deco=1`），光照 7 照舊；D-18 的「外殼格逐格 `equals`、修復因此補上」照舊成立（目標換成 R-3 的表）。 |
| 本文 5.5 末段「要增刪其他檔案或改對應，依 [R⑦] 改 spec 先問」 | 補充：R-4 預先允許的 `floor_cross` 替代對應不必再問。 |
| 本文 5.6「改到…屬性結構（含…增加燈條以外的依位置裝飾）時，依 [R⑦] 先問」 | 補充：R-3 的裝飾已由 [Q38] 裁示；G01 可調的範圍見 R-4 最後一段。 |
| M2 lateral spec `2026-09-18-m2-lateral-buff-maintained-design.md:48`（入口 Controller「兩側與內側是基岩，原版 client 瞄不到」） | 補充：改成合金（帶裝飾）；理由（不透光的完整方塊，原版 client 瞄不到）照舊成立。 |
| M5§9.2 :536（本文第 15 節已取代為「shell 用合金…燈條」） | 補充：shell 的目標是 R-3 的表。 |
| [Q5] 選項說明「基岩外殼與尺寸不變」、[Q5] 未選「裝飾方塊與改結構」 | 補充：裝飾是合金的方塊狀態（不是裝飾方塊、不改結構），能量柱只有粒子；「尺寸不變」照舊（[Q37]）。 |
| 本文第 15 節 :1210 的外觀維護例外（`lamp`、`panel`、外殼轉換與燈條格的 `strip`） | 補充：`strip` 改成合金的 `deco`、`facing`；寫入條件不變（只在 presence NONE 或永久封存已解除、結構完整時）。 |

### R-15　設計決定（補進第 8 節）

| ID | 決定 | 理由 | 替代方案（不採用） |
| --- | --- | --- | --- |
| D-45 | 合金以 `deco`（`IntProperty` 0～9）與 `facing`（`HORIZONTAL_FACING`）取代 `strip`，狀態 40。 | [Q38] 所選說明「合金加一個「裝飾」屬性」；只換一面的圖需要知道朝向（D-46），所以實際是兩個屬性；兩個都是原版類別（[D-16]）；取代 `strip` 讓目標表只有一份。 | 保留 `strip` 另加兩個屬性（80 個狀態、有不合法組合）；mod enum `EnumProperty`（違反 [D-16] 的原則）；每種裝飾一個新方塊（掉落、tag、配方、結構判定都要跟著改）；六向 `FACING`（地板與天花板不需要，狀態 60）。 |
| D-46 | 位置表與上色面照 R-3；只有上色面畫裝飾，blockstate 以 `y` 旋轉。 | [Q38]「依位置只換朝艙內（正面的則是朝外）那一面的圖」；v1.3 燈條「四面都畫、靠剔除」只對夾在兩格之間的格成立，門框格與內壁格的另一面露在艙外或門口；`y` 旋轉同時轉頂面材質與 cullface（javap 核過，R-3）。 | 四面都畫（內壁的圖露在艙外、門框的燈條露在側牆與門口）；只用剔除而不加朝向。 |
| D-47 | 光條類 7、通風口與格柵 0（R-4）。 | [Q38]「光條類的格像控制器燈條一樣發光」，燈條是 7（[D-41]）。 | 全部發光；全部不發光；更亮（≥12 會融化附近的雪與冰）。 |
| D-48 | 能量柱：燈號 3、4 時，原艙與投影艙都有；在 Controller 的排程刻（每 20 ticks）送 `DUST` 紫色、count=0、非強制的粒子，每次至多 12 個；另開類別，不改 `ChamberGlowEmitter`。 | [Q39]「燈號是旅程中或通道開時」「沿用既有輝光粒子的做法」；燈號兩種艙都有；排程刻已在跑，不必新增 server tick 迭代；`DUST` 避開 M8 T12A 測試的辨認條件；另開類別不動既有 24 個封包的斷言。 | 新增每 5 ticks 的 server tick 迭代（要維護一份「正在發光的艙」集合與它的生命週期）；只原艙；用 `END_ROD`／`DUST_COLOR_TRANSITION`（會被 T12A 的測試誤認）；放發光方塊（違反「不佔格」）。 |
| D-49 | 走廊頁一般合金、入口艙用 `ShellTargets.target`；舊走廊不轉；入口艙的門維持單格面板。 | [Q40]「走廊頁只換材質」「入口艙套用和艙相同的裝飾」「走廊門維持單格面板」；走廊每趟重建、結束清空（讀碼，技術席核過），舊材質只出現在升級當下那一趟。 | 走廊頁也加裝飾（[Q40] 未選）；另寫走廊的轉換（要在租約保護內另開寫入路徑，換來一趟的外觀）。 |

第 8 節的表裡，[D-35]、[D-38]、[D-41] 的列保留、ID 欄加註取代關係；[D-18]、[D-31]、[D-33] 的 `strip` 字句已在第 8 節改寫；表末加一列指向本表。

### R-16　controller 讀法與決定（待使用者知悉）

**controller 的決定（2026-12-11 15:1x，照錄 SDD `spec-amend/decisions.md`）**：「都採草稿建議的選項：」
1. 「⟨C-1⟩ (a) `deco`＋`facing` 取代 `strip`（`deco`＝1 是 Controller 燈條）；T5 的 GameTest 案名不改。」
2. 「⟨C-2⟩ (a) 圖面字面：直燈條 x=0／6、y=2～4，燈點 x=0／6、y=1 與 5，四角素面；T7 截圖時再請使用者確認。」
3. 「⟨C-3⟩ 初版照修訂 R-3；G01 選 (a)：同類同面內移動或增減格位算可調（改表＋測試、走 production 門檻），增減種類與改面仍依 [R⑦] 先問。」
4. 「⟨C-4⟩ (a) 通風口在內壁最下排、光柱正下方。」
5. 「⟨C-5⟩ (a) 光條類 7，通風口與格柵 0；T7 可調。」
6. 「⟨C-6⟩ (a) 原艙與投影艙都有能量柱。」
7. 「⟨C-7⟩ (a) 沿用 Controller 的排程刻，每 20 ticks，用壽命較長的 `DUST`；告知使用者（第 39 題選項說明寫「每隔幾 tick」，又寫「沿用既有輝光粒子的做法」，controller 取後者）。」
8. 「⟨C-8⟩ (a) `DUST` 紫色、count=0、新類別 `ChamberColumnEmitter`，不改 `ChamberGlowEmitter`。」
9. 「⟨C-9⟩ (a) 舊走廊頁與入口艙不轉；T6A Step 0 核所有釋放路徑，不成立就停下改 spec。」
10. 「⟨C-10⟩ (a) 一片 T6A。」
11. 「⟨C-11⟩ (a) T6 照現在的草稿結案，T6A 換掉 `strip`。」
12. 「⟨C-12⟩ (a) 入口艙的門維持單格面板。」
13. 「⟨C-13⟩ (a) 文末新節為主，加上 B 部分「必要」的逐句修改。」
14. 「⟨C-14⟩ (a) 光照外漏寫進已知限制。」
15. 「⟨C-15⟩ (a) 走廊牆照 T6 閘門送 `m9.mine_refused_projection`；告知使用者。」
16. 「⟨C-16⟩ (a) 照第 39 題「含封存」；告知使用者。」
17. 「⟨C-17⟩ (a) digest 把合金寫成基岩字串、期望值不變，材質另由逐格測試驗。」

**controller 的決定（2026-12-11 16:0x，修正輪 1 帶出的 N-1～N-5，照錄 SDD `spec-amend/decisions.md`）**：「都照草稿的寫法：」
- N-1：「H09（外包紅石夾層與裝甲實際蓋一次）是選做，不擋完成定義 (c)。」
- N-2：「G01 改格位時，T7 實作者改程式與測試端的表，controller 在 T7 結案文件同步 R-3。」
- N-3：「能量柱「每次至多 12 個」是 spec 固定上限，T7 不能改。」
- N-4：「`facing` 的寫入守門只認 `AdaptiveAlloyBlock.FACING` 的寫法，其餘殘留接受，由行為測試涵蓋。」使用者 2026-12-11 的輕量裁示之後，不新增原始碼正則守門：`facing` 不另設守門，只靠行為測試（V24、V25）。
- N-5：「貼文的「平常 IDLE 只亮微光」「天花板凹槽」讀成不在第 38、39 題範圍，這次不做；寫入 spec 之後告知使用者。」

**已告知使用者**（2026-12-11，在對話中；使用者都還沒有回應）：第 7 點（能量柱每 20 ticks，沿用既有輝光節奏）、第 15 點（走廊牆改合金後挖牆會看到挖不動的提示）、第 16 點（永久封存仍佔住的艙會一直有能量柱），三點在 15:1x（json `toldUser`）；第 24 點（N-5：IDLE 微光與天花板凹槽不做）與第 26 點（技術席 T-M3：發光格朝外那一面也亮）之後告知。decisions.md 記載：其餘待知悉的項目在寫入 spec 之後一起告知。

**待使用者知悉（第 24、26 點已告知，其餘寫入之後告知；除註明者外都是 controller 的讀法）**：
18. 第 38 題所選說明寫「合金加一個「裝飾」屬性」，實際是兩個方塊狀態屬性：種類（`deco`）與朝向（`facing`），因為只換一面的圖要知道朝哪一面（R-2、[D-45]）。
19. 貼文寫「地板微光十字」，地板十字的光照初值是 7（和燈條同亮，照第 38 題「像控制器燈條一樣發光」），T7 截圖時可以調低（R-4）。
20. 走廊入口艙的燈號恆為 0，入口艙沒有能量柱；入口艙在旅程中看得到的裝飾只有地板、天花板、後壁（R-7，讀碼）。
21. 協調失敗時的保護也是燈號 3，那時也會出現能量柱（R-8，推論）。
22. 青色通風口不在第 38 題的題目，來自貼文「內壁垂直紫光條、青色通風口與地板微光十字」（R-1）。
23. 第 39 題題目的「離地 1～3 格」與貼文的「艙心 (3,2..4,3)」：把貼文座標讀成 7×7×7 的 local 座標（R-0）。
24. 貼文的「平常 IDLE 只亮微光」沒有做成隨狀態變化：裝飾的光照固定，隨燈號變化的只有能量柱；「天花板…凹槽」不做，天花板核心是一張圖（R-1）。
25. 正面燈點的位置照圖面（燈點和門的上、下緣同高，四角素面），T7 截圖時再確認（第 2 點）。
26. 發光的裝飾也會照亮艙外，夜裡從艙外看得到外牆上較亮的格（光柱的位置）、懸空艙底下的十字；T7 可以降低光照，或改成亮色材質、光照 0（R-4、R-11）。
27. 能量柱只有 32 格內看得到，粒子設定為「最少」時可能看不到（原版推論）；柱子大致連續但會閃爍（R-8）。
28. 升級當下若有一趟旅程在走廊裡，那一趟的走廊仍是基岩，下一趟起是合金（R-7）。
29. [Q37] 的使用注意：外層夾層與裝甲不受保護、不會出現在投影艙；正面要留門口與 Controller（R-11）。
30. 挖下帶裝飾的格得到一般合金，玩家放不出裝飾；裝飾由艙自己在閒置時補上（R-9）。

## 勘誤（2026-12-12，M9 整分支審查後；使用者 T15 第 1 題）

M9 的整分支規格席審查（M9 SDD `t15/review-branch-spec.md` 的 Q-1～Q-3；源頭是 T12 品質席 M-8、T10 規格席 M-2、T11 規格席 M-1）發現三處說明與現行程式不符；遊戲行為與程式都不變。使用者 2026-12-12 選「三處都照實更正（建議）」，選項說明：「在 spec 文末勘誤節照實改寫這三處的字句（註明是推論不可達的防禦分支、一般門旅程不會出現「已還原」），程式與遊戲行為都不變；寫入後由一席核對字句。」（題目與選項原文照錄於 M9 SDD `user-m9-t15-ruling-20261212.md`；所選選項的說明也記在 M9 note「第十六次」。）為了不讓既有行號位移，本文（2.3、2.4、4.2、[D-9]、[D-29]、第 9 節、V06、第 12 節、第 14 節、第 15 節、第 16 節 B.11）不改；與本節衝突時，以本節為準。

### E-2　接管的「要等（TAKEOVER）」在遊戲內推論不可達

- 原文：
  - [D-9] 理由欄：「已拆除艙的一般門旅程會照常走完（M8 第 6 節），期間它的外殼不能被接管；改成技術等待，由 5 分鐘上限收尾，而不是永久封存（M5 :554 原本的處置，第 16 節 B.11）。」
  - 第 14 節：「**接管要等**：舊艙已拆除但還有一般門旅程在進行時，新艙到那個宇宙要等，最多 5 分鐘後取消這趟（[Q18]）。」
  - 第 16 節 B.11：「舊艙已拆除但旅程還在進行時，改成技術等待、5 分鐘後取消這趟」。
- 實際（讀碼；T12 品質席 I-1 前提再核，M9 SDD `t12/review-quality.md`）：
  - 原艙的 registry 紀錄只經 `ChamberRegistry.removeOrigin` 移除（呼叫端只有 `ChamberLifecycleService.completeRemoval`），條件是 power state 為 OFF。三個入口（創造模式攻擊的 `mayMutate`、生存挖掘的 `SurvivalMining.permits`、setBlockState 的保護閘門）另外要求本 server instance 的供電協調已算出 OFF（`ChamberProtectionService` 的 `reconciledOffOrigins`；存檔裡留下的 OFF 不算）。
  - 舊艙只要有永久封存以外的列，供電協調就到不了 OFF：MEASURED／DORMANT 的 `returnToOrigin` 不會成功；COLLAPSING、可重試的 SEALED、PASSAGE_READY 只設 POWERED 或 RETURNING；只有全部列都是永久封存時，M7 v1.6 D 的解除路徑才設 OFF。有暫占或 runtime 時同樣到不了 OFF；走廊 reservation 跟著 session，有 session 時艙是忙碌的，同樣到不了 OFF。
  - 有 HOME 列或一般門列時，拆除另被 `HomeRootFence.permitsRemoval` 擋下。
  - 所以「舊艙已拆除，卻仍有永久封存以外的列、runtime、暫占或走廊 reservation」在遊戲內推論不可達。M4～M8 的舊版是否曾在還有舊列時讓艙到 OFF，沒有逐版核對。
- 勘誤：
  - [D-9] 理由欄的那一句改讀為：「依現行拆除規則（拆除要 OFF；有永久封存以外的列時到不了 OFF；有 HOME 列或一般門列時拆除另被拒），已拆除的艙不會留下進行中的旅程。『要等（TAKEOVER）』是防禦分支：萬一出現（例如繞過遊戲內的拆除路徑），以技術等待由 5 分鐘上限收尾，而不是永久封存。」
  - 第 14 節「接管要等」那一點改讀為：「**接管要等（防禦分支）**：依現行拆除規則，遊戲內推論遇不到；萬一舊艙已拆除而仍有旅程紀錄（例如繞過遊戲內的拆除，或舊版留下的存檔，未核對），新艙到那個宇宙要等，最多 5 分鐘後取消這趟（[Q18]）。」
  - 第 16 節 B.11 的「舊艙已拆除但旅程還在進行時」同樣讀成上述防禦情況。
- 不變：4.2 的三態表與判定、[Q18] 的讀法、V14 (2)(3) 的驗收（以 fixture 造出這個狀態）。「要等（CONFIRMING）」的暫時等待（舊艙的資料讀不到、有未確認的寫入）在遊戲內仍走得到，不受本節影響。

### E-3　[D-29]「同一 instance 收斂成移除時補設 latch」是防禦分支

- 原文：2.4 舊列的第一個子點、[D-29]、第 9 節「舊列逾時：終局結果不明」那一列、V06 (5)、第 12 節 `CollapseService.java`、`OriginDoors.java` 那一列的「收斂成移除時補上鎖」、第 15 節上鎖事件第 5 種的「含同一 instance 內收斂成移除時」。
- 實際（讀碼；T10 規格席 M-2，M9 SDD `t10/review-spec.md`）：
  - QUARANTINED：舊列的取消在 `terminate` 回 QUARANTINED 時，該 SID 一定在 flushed 裡（`SessionRecoveryState.java:711-718`），之後其他 flush 對隔離中的 SID 只寫上一份 flushed authority，而 `convergeQuarantined` 以記憶體內的 flushed 為目標，COLLAPSING 原樣保留（`:449-451`、`:472`）。
  - ROLL_FORWARD_PENDING：`terminate` 只在 `quarantine` 回 false 時回 ROLL_FORWARD_PENDING（`:718`），而 `quarantine` 只在 current 仍有這一列、在 roll-forward 中、已 checked 時才回 false（`:433`），所以收斂的目標仍是那一列，不是移除。
  - 所以在同一個 server instance 內不會收斂成移除，「收斂成移除」沒有自然路徑。
- 勘誤：上列各處描述的行為保留，改讀為防禦分支（推論不可達）。V06 (5) 的驗收讀為：「以模擬造出『同一 instance 收斂成移除』時，原艙 latch 為真。」
- 不變：「重啟之後才收斂成移除，不設 latch」的已知限制（第 14 節）。

### E-4　一般門列的取消不會回 RESTORED

- 原文：
  - 2.3：「一般門列新入口在核對時不 mint，或 `latchHomeClose` 回 REJECTED 或 RESTORED」；
  - 2.4 一般門列：「REJECTED／RESTORED 時」；
  - V06 (1)：「以 journal 寫出故障注入讓取消回 RESTORED」（一般門列的那一案；V06 原寫在 ExploreDoor 段，依使用者第 32 題在 PrepareTimeout 段）。
- 實際（讀碼；T11 規格席 M-1，M9 SDD `t11/review-spec.md`）：`latchHomeClose` 走 `commitHomeEdge(…, restore=false)`（`SessionRecoveryState.java:824`），而 `finishHome` 在 `!restore` 時只會回 ROLL_FORWARD_PENDING（`:924`），所以一般門列的取消不會回 RESTORED。
- 勘誤：
  - 2.3、2.4 的一般門列讀為「回 REJECTED」（RESTORED 只適用舊列）。
  - V06 (1) 依列的種類分開讀：舊列是「以 journal 寫出故障注入讓取消回 RESTORED」；一般門列是「以 testmod 讓取消在寫入前被拒（REJECTED）」。兩者驗的是同一個「照常推進、取消退避記一次失敗」的分支。
- 不變：這個分支的行為（不送逾時提示、門仍由 PREPARE 擁有、準備照常推進、取消依自己的退避重試）。

## 勘誤（2026-12-13，使用者整合裁示第 4 題）

M9 的整分支規格席審查（M9 SDD `t15/review-branch-spec.md` 的 4.3 節與 M-3）指出六處字句與已核准的做法不同步；都不涉玩法、不是縮小驗收，程式與遊戲行為都不變。使用者 2026-12-13 選「在 spec 文末加勘誤（建議）」，選項說明：「在 spec 文末加一節勘誤照實列出六點，正文不動；併進整合狀態文件那一筆，一席文件審查。」（題目與選項原文照錄在 M9 note「範圍裁示」第十八次的「裁示原文」小節；M9 SDD 的原文檔隨工作樹刪除。）本文（1.1、2.5、第 12 節、第 15 節、V01、V08、V32、R-12）不改；與本節衝突時，以本節為準。

### E-5　V01 的常數名

- 原文：1.1 名詞表「準備逾時」列與 V01 的「`PREPARE_TIMEOUT_TICKS`＝6000」。
- 實際：程式的常數是 `PrepareTimeout.LIMIT_TICKS`（`collapse/PrepareTimeout.java:14`），值同為 6000。
- 勘誤：兩處的 `PREPARE_TIMEOUT_TICKS` 讀為 `PrepareTimeout.LIMIT_TICKS`。值與判定不變。

### E-6　V08 的「逐點」與 V32 的「另以原始碼守門」

- 原文：V08「`DestinationPreparer` 每個 `Step.Waiting`／`Readiness.Waiting` 的產生點都帶 2.5 表中的類別（逐點）」；V32「另以原始碼守門：client 分支只經這個純函式回傳…」。
- 實際：使用者 2026-12-11 的輕量裁示禁止新增綁死實作細節的原始碼正則守門（M9 note「使用者裁示：輕量驗證與開發節奏」節）。V08 改成產生點的對照表 JUnit（`M9PrepareWaitTest`）加每個類別至少一個 GameTest 行為案，造不出行為案的產生點由對照表鎖住（T9 結案）；V32 的原始碼守門（plan 原列的 `M9ClientAttackTest#clientBranchOnlyReturnsThroughPureFunction`）取消，純函式的逐一列舉照做，真 client 由人工 smoke H08 驗。
- 勘誤：V08 的「逐點」讀為「產生點的對照表 JUnit，加每個類別至少一個行為案」；V32 的「另以原始碼守門」那一句不適用。

### E-7　第 12 節的 `ChamberProtectionService.java`「不改」

- 原文：第 12 節修改範圍表 `chamber/ChamberProtectionService.java` 那一列「不改」；R-12 的「`chamber/ChamberProtectionService.java` 仍不改」。
- 實際：T6 新增 package-private 的 `attachedRegistry(ServerWorld)`（`chamber/ChamberProtectionService.java:82`），給生存挖掘判斷 registry 是否健康（`chamber/SurvivalMining.java:109`）；T6 的一席審查判為可接受的偏離。保護規則沒有改。
- 勘誤：兩處讀為「只新增 package-private 的 `attachedRegistry`；保護規則不改」。

### E-8　第 15 節的 `strip=true`

- 原文：第 15 節「M5§9.2 :536」那一列的「Controller 左右兩格是 `strip=true` 的燈條」。
- 實際：v1.4 修訂以 `deco`＋`facing` 取代 `strip`（R-2、R-14），Controller 左右兩格的燈條是 `deco=1`；R-14 補充了「shell 的目標是 R-3 的表」，但這一列的 `strip=true` 字句沒有跟著改。
- 勘誤：讀為「shell 的目標是 R-3 的表；Controller 左右兩格是 `deco=1` 的燈條」。

### E-9　2.5 HOME 表的 ROOT

- 原文：2.5 HOME 列表的 ROOT 列「…或 A 的核對是 UNKNOWN（`rootUnknown`，`:431`）」。
- 實際：`HomeWait.classify` 也把 `RootStatus.LOW` 歸成 ROOT（`collapse/HomeWait.java:23`）。PREPARE 以 `requirePower=false` 核對，推論不會回 LOW，沒有實害（整分支規格席 M-6）。
- 勘誤：ROOT 列讀為「A 的核對是 UNKNOWN 或 LOW」。

### E-10　V17 的「AST 抽出的新核對段」（plan 第 9 節）

- 原文：plan 第 9 節 V 對應表 V17 列「定向 `-Only w10,takeover` 與 AST 抽出的新核對段」（plan Task 14 S3 同）。這是 plan 的字句，不在 spec 本文；整分支審查把它列在同一組，這裡一併記下。
- 實際：T14 依輕量裁示（不新增驗證腳本的負控 fixture）沒有做 AST 抽出與兩個負例；run-all 的新核對段（7c）第一次實跑在 Tier 3 的第一次 `run-all-8be3cf69da52458684d42adc9ec305a5`（HEAD `4092727`；執行期步驟全過，summary 因 per-test begin 呼叫的空格 FAIL），通過的是第五次 `run-all-cc07f0dee91944a091c0834667e3c198`（HEAD `771b1db`）：自然 `END ALL exit=0`，SUMMARY `m9takeover=2`。
- 勘誤：V17 的定向證據讀為「`-Only w10,takeover` 加 Tier 3 的完整回歸」。
- 不變（E-5～E-10）：玩法、程式、各 V 的其他驗收內容。

## 修訂（2026-12-16，Linux dedicated server 支援）

第 1010 行平台訊息的中英文字句由 [Linux spec](2026-12-16-linux-server-design.md) 第 4.1 節取代，key 不變；正文不動。
- zh_tw：「存檔所在的磁碟或系統不支援量子旅行，不能出發。」
- en_us：「This save's drive or system does not support quantum travel.」

## 修訂（2026-12-17，投影艙複製紅石電路＋A 沒電時投影艙不能出發）

正文不動，以下取代對應字句。規則與編號見 [投影艙電路 spec](2026-12-17-projection-circuit-design.md)（下稱「本文」）。使用者裁示原文在 G2 note `docs/implementation-notes/2026-12-17-g2-exploration-log.md` 的「下一個任務的裁示：投影艙複製紅石電路」與「下一個任務的追加裁示：A 沒電時的出發規則」兩節，設計裁示在本任務 note `docs/implementation-notes/2026-12-17-projection-circuit.md` 的「設計裁示」節。實作後的補充見本文文末「實作後修訂」。
- **PC-1**（3.2 原因分類，`M9:405` 起；3.3 送出規則，`M9:418` 起）：
  - 原文：出發被拒的原因五類。
  - 讀為：加上 A 檢查的類別，共十一類：檢查中、A 沒電、停用、結構不完整、身分不符，以及防禦用的已拆除（本文 4.3、D-13）。`StartRejection` 每一類改帶完整的 translatable key，既有五類的 key 與字句不變。
  - 差別：新類別被拒之後設重試記號，要親手開關門才再試（本文 4.4）；既有五類仍是原因消失後自動出發。送出規則照 3.3（約每 10 秒一則、同 tick 壓住艙體字句）。逾時提示不在任何一次呼叫之內，由等待段直接送。

## 修訂（2026-12-19，小收尾 1.3.2）

正文不動，以下取代對應字句。依據 [小收尾 spec](2026-12-19-small-wrapup-design.md) 3.1；使用者裁示原文在 note `docs/implementation-notes/2026-12-19-small-wrapup.md` 的 Step0 第 1 題。
- **SW-1**（第 10 節字句表「出發被拒：資料」那一列，`M9:1011`）：`message.quantumchamber.m9.start_rejected.data_unavailable` 的字句改成「旅行資料無法讀取：剛重新載入設定就稍後再試，一直出現請找管理員。」，英文「Travel data can't be read. If settings were just reloaded, try again later; if it keeps happening, ask an admin.」。原因分類（`M9:411`，凍結候選 context 失敗的各種原因都歸這一類）與送出規則不變。

## 修訂（2026-12-22，1.3.3；使用者同意）

正文不動，以下取代對應字句。規則見 [1.3.3 設計](2026-12-22-fix-1-3-3-design.md) 的 S11。
- **2.1 適用範圍表「RESOLVE、WAITING」那一列**：WAITING 改為有上限、有提示。理由「不困人」只對人成立，艙本身會無限期被占用。上限、總時間與自動繼續的規則見設計 S11 與 M5 spec 文末修訂。
- **7.2、D-4、D-5（`PREPARE_TIMEOUT` 只用於一般門列）**：1.3.3 起也用於選門之後等待到期的取消，含 HOME 列（設計 S19）。HOME 列「準備中」不設上限的規則不變。
- **2.5 的提示表**：等待另有四則（沒有供電、被停用、結構不完整、即將繼續），節奏相同。逾時的字句沿用「目的地準備逾時，這趟已取消」。

## 修訂（2026-12-23，1.4.0；使用者同意）

正文不動，以下取代對應字句。規則、驗收見 [1.4.0 設計](2026-12-22-release-1-4-0-design.md) 的 W1、W2、W4、W5，裁示原文在 note `docs/implementation-notes/2026-12-22-release-1-4-0.md` 的「整合裁示」節。
- **第 10 節字句表**：
  - `start_rejected.corridor_full` 改成「走廊容量已滿，空出來後會自動出發；等待時藥效照常消耗。」
  - 新增 `start_rejected.border_too_small`「世界邊界太小，放不下量子走廊，請找管理員。」
  - 新增 `corridor_wait.space`「走廊空間不足，前方暫時不會延伸；已經出現的門不受影響，空出來後會自動延伸。」（換頁等待滿 200 ticks 起，每 200 ticks 一則）。
  - 新增 `message.quantumchamber.journal_stopped`「旅程紀錄已停止寫入，要重開伺服器才會恢復，請找管理員。」，用在確定要重開才會恢復時；普通的暫時寫不進去維持原句。
  - 新增 `message.quantumchamber.passage_not_crossed`「還沒穿過量子膜，請走回艙內再走出來一次。」（M5 spec 10.3 的修訂）。
  - 新增 `message.quantumchamber.universe_limit_nowhere`「平行宇宙已達上限，目前沒有別的宇宙可去。」（聊天欄，M4 spec 的修訂）。
- **出發被拒的類別**：加「世界邊界太小」與「旅程紀錄已停止寫入」。
