# M8 連續穿越：實作紀錄

本檔記錄 M8（連續穿越）的範圍裁示、Step0 與之後各 task 的實際狀態。本檔的「範圍裁示（2026-12-06）」節與「使用者裁示：投影艙出現時的粒子與佔位致死（2026-12-08）」節是 M8 範圍的使用者決策來源，binding spec 據此定義技術契約；M7 沿用的規則見「沿用 M7 的常駐規則」節與 AGENTS。

## 最新：M8 整合與工作樹退役（2026-12-10）

狀態：M8 已完成並整合。完成定義（spec 11.3）的 (a)～(c) 見「T15 結案（2026-12-10）」節；(d) 依使用者 2026-12-10 的裁示完成：main 以 `--ff-only` 前進到 `197a132` 並 push，tag `m8` 打在 `197a132`。裁示原文見本節末的「裁示原文」小節與 AGENTS「M8 整合與工作樹退役專屬裁示」。

- CI：`197a132`（T15 結案文件）的同 SHA CI run 48453800363（push）attempt 1，12 個 job 全 success（M7 Main 414、Corridor 359、Select 333、Passage 297、HomeDoor 340、Entry 355、EntryTrip 264、ExploreSelect 397、ExploreDoor 310、ExploreTrip 315、Scale 211 秒，都低於 450 秒回報線；windows-native 的原生 1068、normal 108、M5 480、M6 563 秒）。plan Task 15 的「文件」核取框依此在本筆勾選（T15 結案文件寫成時這個 CI 還沒有，行末寫「讀回之後由下一筆文件處理」；比照 M7 整合文件勾 M7 plan :424）；「main ff-only、tag、worktree 退役」框仍不勾（工作樹在本筆 push 之後才退役）。
- main：主 checkout（乾淨、branch `main`）`fetch` 之後 `merge --ff-only 197a132`，`push origin main`（`acec10f..197a132`），`ls-remote` 讀回 `197a13261655685efe10e5af592e4cb5151ef015`。主 checkout 沒有未追蹤檔要先移出。
- tag：annotated tag `m8` object `ee799b8126c3147df854d52a8a293a56733c99f9`、peeled `197a132`，已 push 並讀回；之後不移動。
- 本筆整合狀態文件只在 feature 分支；main 是否再前進到本筆另問使用者（比照 M7）。
- 工作樹：`.worktrees/m8-continuous-travel` 依裁示在本筆 push 之後不備份刪除；`run/`（約 81 GB）與 `.superpowers/`（約 51 GB，M8 SDD ledger、報告與驗證 root）一起刪除，以本 note 的文字紀錄取代。人工 smoke 的單人世界 `QC-M8-SP-20261209` 在 repo 外證據夾 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-09-m8\world-backup\` 有整份複本（證據夾保留）。分支 `codex/m8-continuous-travel` 在本機與 origin 保留；`.worktrees/m6-w10-m5-producer`（W10 producer）保留。刪除結果由下一個 milestone 開工時的文件記錄。
- 另外刪除的備份與暫存（使用者多選勾選，見 AGENTS 裁示的「清理」）：M1～M4 舊工作樹備份 `C:\Users\Ben\Documents\QC-m1-m4-worktree-backup-20261001\`（139566 檔、30.88 GB，`MANIFEST-sha256.txt` 的 SHA-256 `6811AB31A7B71D9552373F0E7811DBBCA53835F816A68FD4C79D8A758BA9CF50`）、`QC-acceptance-evidence\release-server-2026-12-04-m7`（214 檔、0.25 GB）與 `release-server-2026-12-09-m8`（297 檔、0.29 GB）。刪除前核對路徑唯一、不是 reparse point（內部也沒有）、沒有程序使用、`session.lock` 都可獨占；刪除後讀回不存在。Git 追蹤的程式與腳本沒有讀這些路徑（只有文件提到，本筆已改 AGENTS 與根目錄 README 的說法）。下次架人工 smoke 的 release 伺服器要重新下載 Fabric 官方 server launcher（M7、M8 用的同一份 `fabric-server-launch.jar`，SHA-256 `5B993982…D9D8B` 記在 M7 人工清單 `docs/manual-acceptance/2026-11-13-m7-manual-smoke.md`），屆時先問使用者。對話暫存檔在工作樹刪除後清掉。使用者自己世界的備份 `QC-acceptance-backup-20260924` 保留。
- 環境：Remember 外掛在 M8 測試期間停用（`~/.claude/settings.json`），2026-12-10 已提醒使用者恢復，不由 controller 改設定。
- 下一步：和使用者確認下一個 milestone 的範圍與優先序，再另開新的 worktree 與 branch。

### 裁示原文（2026-12-10，AskUserQuestion；題目與選項由 controller 撰寫）

第一次三題（單選），使用者都選建議項：
1. 題目：「M8（連續穿越）T1～T15 都已結案：最終版本 531cf14 的本機完整回歸通過、它的 CI 全綠，結案文件 197a132 已 push、CI 正在跑（約 1 小時）。main 目前在 acec10f（M7），可以 --ff-only 快轉到 197a132（78 筆）。main 要怎麼處理？」選項：「CI 綠後快轉（建議）」——「等 197a132 的 CI Windows 各 job 全 success（或依單一 job 重跑規則通過）後，主 checkout 以 --ff-only 前進到 197a132 並 push main。主 checkout 目前乾淨，不用先搬檔。」；「先不合併」——「main 留在 acec10f，M8 只在 feature 分支 codex/m8-continuous-travel。」
2. 題目：「要不要在 M8 結案文件那筆 commit 197a132 建立 annotated tag m8（比照 m7 打在 T8 結案文件那筆）？」選項：「建立 tag m8（建議）」——「CI 綠後在 197a132 建立 annotated tag m8 並 push，之後不移動。」；「先不建 tag」——「之後要建時再說。」
3. 題目：「M8 工作樹 .worktrees/m8-continuous-travel 約 132 GB：run/ 81 GB（測試執行目錄與人工 smoke 世界 QC-M8-SP-20261209，repo 外證據夾已有複本）、.superpowers/ 51 GB（M8 的 SDD 紀錄與驗證結果，結案文件已用文字記下最終證據）。要怎麼處理？」選項：「比照 M7 文字紀錄取代備份後刪除（建議）」——說明原文見 AGENTS「M8 整合與工作樹退役專屬裁示」；「先備份到 repo 外再刪」——「把 .superpowers/sdd（約 7 GB，ledger 與報告）複製到 repo 外並記 SHA-256 後再刪工作樹；run/ 與驗證結果不備份。」；「先保留」——「工作樹暫時不動，之後再決定。」

之後使用者原話「好，避免一直備份佔用太多空間且佔存檔也都要清掉」。controller 盤點後再問一題（多選）。題目：「M8 工作樹（約 132 GB）已同意不備份直接刪。除此之外，下列哪些備份或暫存檔也要刪？（可複選；未勾的照留。各測試階段的驗收證據夾 `QC-acceptance-evidence\<日期>` 與主 checkout run/ 裡你的世界「量子盒」「新的世界」不在清單內、不動。）」選項：「對話暫存檔（0.6 GB，建議）」、「M1～M4 舊工作樹備份（30.9 GB）」、「smoke 用的 release 伺服器（0.5 GB）」、「自己世界的備份（0.1 GB，不建議）」。使用者勾前三項（其中「M1～M4 舊工作樹備份」與「smoke 用的 release 伺服器」兩項，controller 沒有標「建議」），沒勾第四項，並以文字問「我的理解是你都能理解並重建都在GIT與記憶裡與文件裡所以刪除沒問題對嗎」；controller 的回答見 AGENTS 裁示節的「清理」。

## T15 結案（2026-12-10）

狀態：T15（收尾，plan Task 15）以最終 code pin `531cf14d3ede8d83186c6751ddfb40d97269b1af` 結案，M8 的 T1～T15（含 T12A）都已結案。production 的最後一筆是 `eb2ed55`（人工 smoke H05 的修正），`531cf14` 只改 testmod；最終 code pin 之後只有本筆文件。完成定義（spec 11.3，本檔「沿用 M7 的常駐規則」⑤ 的四件事）：(a) 自動證明 V11（T14）、人工 H01、H02 PASS；(b) 本機完整回歸 `run-all-63cb81bd…`（2 時 22 分）自然 `END ALL exit=0`，同 SHA CI run 48323375571（`531cf14`）attempt 1 的 12 個 job 全 success；(c) 人工 smoke 有結果（H04 未驗，理由見下）；(d) main ff-only 與 tag `m8`，各自另問使用者（下一步）。

玩家看到的改變（T15）：
- 按 Controller 親手關門時，拒絕原因的提示不再被 Controller 自己的狀態字句（例如「艙門已切換；量子功能已停用或結構無效。」「艙體已進入量子準備、活動或安全返還狀態。」）蓋掉：「原艙已拆除，這座投影艙不能再出發。」、「無法確認這座投影艙的身分，不能出發。」與「這座艙已有旅程進行中」（人工 smoke H05 重驗 PASS；另兩則由 GameTest 驗）。字句與送出時機不變。
- 根目錄 README 依 plan Task 15 更新（見下方「README」）。

還沒做完的：
- main ff-only、tag `m8`、工作樹退役：各自另問使用者（完成定義 (d)）。M8 工作樹的 `run/` 有人工 smoke 的單人世界 `run/client-base/saves/QC-M8-SP-20261209`（整份複本在證據夾的 `world-backup/`），`.superpowers/` 有 M8 SDD 與驗證 root；退役前依 AGENTS「Git 邊界與分支策略」的一般規則，或使用者另給的專屬裁示處理。（這是 T15 結案時的紀錄；之後已問使用者並處理，見上方「最新：M8 整合與工作樹退役（2026-12-10）」節。）
- 試玩版：要不要作，另問使用者（同 T12A 結案節）。
- 環境（與 M8 程式無關）：Remember 外掛依使用者 2026-12-09 的選擇在測試期間停用（`~/.claude/settings.json` 的 `remember@claude-plugins-official` 是 `false`）；完整回歸與人工 smoke 都已結束，要提醒使用者恢復。

- 內容：
  - `766a7e8`（`docs(m8): T12A 窄審的 production Javadoc`，`ProjectionArrival.java`、`ProjectionWriter.java` 2 檔 +7／−5，只改註解；M8 SDD `t15/from-t12a.md` 的三項）：`javap -c -p -s` 去掉 LineNumberTable 之後 7 個 class 逐行相同，`CollapseServiceTest` 29／29、`M7ExploreArrivalTest` 2／2。
  - `49234af`（RED，`M7HomeEntryGameTests.java` 1 檔 +12／−1）、`eb2ed55`（修正，`ChamberControllerBlock.java`、`ChamberSessionGateway.java`、`SuperpositionSessionManager.java` 3 檔 +30／−1）、`531cf14`（修正輪 1，`M7HomeEntryGameTests.java`、`M7ExploreDepartureGameTests.java` 2 檔 +48／−5）：見下方「H05」。
  - 本筆文件：`README.md`、人工清單、本檔、AGENTS、plan。
  - 中間的 `2bcaf71`（T14 修正輪 2，父是 `766a7e8`）與 `59a1d03`（T14 結案文件）屬 T14，見「T14 結案（2026-12-09）」節。
  - T15 沒有改 T4 檔，沒有加 mixin、相依、存檔欄位或 lang 字句；GameTest 案名與各段案數不變（`Entry` 仍 23 案）。`acec10f..531cf14` 共 77 筆、107 檔（`src/main` 40 檔）。
- H05（人工 smoke 發現的 production bug；修是 controller 的決定，不改 spec、不改字句，不是使用者裁示）：
  - 問題：原艙 A 拆除之後在 B 按 Controller 親手關門，B 不出發、比較器 0（符合），但 actionbar 是 Controller 的一般字句「艙門已切換；量子功能已停用或結構無效。」，不是 spec D-26 的「原艙已拆除，這座投影艙不能再出發。」。`SuperpositionSessionManager.onPlayerClosedDoor` 在門切換中送出提示，`ChamberControllerBlock.onUse` 在門切換回來之後依艙體狀態再送一則 actionbar，把它蓋掉；既有測試只用門板開關門、只核「恰一則」，沒有抓到。引入的是 T6 的 `8594a68`。T6 草稿審查時已讀碼發現這個現象，controller 當時決定不在 T6 修、記入技術債表（2026-12-07 約 16:30 告知使用者，尚未回覆）；T15 的人工 smoke 照 H05 的「應該看到」判 FAIL，controller 改判為 production bug（spec D-26 的提示玩家看不到，Important），在 T15 修正，不回 owning task T6，走 production 的完整門檻。
  - 修法（`eb2ed55`）：`onPlayerClosedDoor` 送出提示時記下玩家與當下的 server tick；`ChamberSessionGateway` 加 default 方法 `consumeClosedDoorNotice`（預設 false）；`onUse` 在自己的門切換之後問一次（讀完就清），同一位玩家、同一個 tick 剛送出的提示成立時直接回 SUCCESS，不送艙體狀態字句。開門、沒有提示的關門與其他 tick 留下的記錄都不成立，字句照舊；REFUSED 等失敗分支在這個檢查之前就回傳。
  - 一併修 `entry_unverified` 與 `chamber_busy`：RED 證實三則都被蓋掉，是同一個機制：`dead_chamber`、`entry_unverified` 被「艙門已切換；量子功能已停用或結構無效。」蓋掉，`chamber_busy` 被 ARMED 時的「艙體已進入量子準備、活動或安全返還狀態。」蓋掉（M8 SDD `t15/fix-h05-report.md` 第 1 節）。`chamber_busy` 屬 M7（T7-2）；一併修是 controller 的決定（M8 SDD `progress.md` 的 Ruling：M7 T7-1 設計 2.2 要求親手關門時提示 chamber_busy，被蓋掉是同一個缺陷，字句與時機不變；若錯，代價是 BUSY 時按 Controller 關門少一則艙體狀態字句），規格席窄審獨立判定可以接受（spec 沒有要求關門時另顯示「艙體已進入量子準備…」，被抑制的只是 Controller 的一般回饋）。
  - RED（`49234af` 的測試＋`2bcaf71` 的 production）：加強 `requireCloseHint`：原本的開、關之後再開一次門、改按 Controller 關門，斷言最後一則 actionbar 就是預期的提示、而且只有這一則（`CLOSE_HINT_OVERWRITTEN`），不新增案名。`Entry` 段 23 案 4 失敗（`dead_chamber_blocks_departure`、`dead_chamber_unhealthy_registry_sends_unverified`、`entry_start_messages_follow_root_status`、`entry_unverified_projection_stays_inert`），`ExploreTrip` 段 10 案 2 失敗（`after_dead_trip_no_departure`、`one_trip_per_chamber_during_b_to_c`）；root `gate-m8-t14-h05-red-Entry-a3550255…`、`gate-m8-t14-h05-red-ExploreTrip-03843847…`。
  - mutation：m1（`onUse` 不理會讀取結果）、m2（不記下玩家）在 `eb2ed55` 以 `CLOSE_HINT_OVERWRITTEN` 殺掉；修正輪 1 的 m3（拿掉 tick 相等）、m4（拿掉玩家相等）以 `CLOSE_NOTICE_LATER_TICK_SWALLOWED`、`CLOSE_NOTICE_OTHER_PLAYER_SWALLOWED` 殺掉（`gate-m8-t14-h05-mut-m3-9c68e894…`、`gate-m8-t14-h05-mut-m4-2d3c3b36…`）；四項都逐位元還原。
  - focused：`eb2ed55`（乾淨 HEAD）的 `Entry` 23、`ExploreTrip` 10、`HomeDoor` 23、`ExploreDoor` 15 都 `M7_VERIFIED PASS`，`-VerifyOnly -SelfTest` 都 PASS；JUnit `M7HomeFeedbackTest` 8／8、`M7ExplorePassageDecisionTest` 10／10、`M7EntryCoordinatorTest` 12／12。`531cf14`（乾淨 HEAD）的 `Entry` 段 23 案 PASS（`m8-h05f1-Entry-531cf14d`，105 秒），`-VerifyOnly -SelfTest` PASS；修正輪 1 沒有改 `ExploreTrip` 段的檔，沒有重跑那一段。
  - 修正輪 1（`531cf14`，只改測試）：關閉品質席 I-1（＝規格席 M-3）——判定的兩個條件（同一位玩家、同一個 tick）原本沒有測試殺得掉。新 helper `requireNoticeScoped`（由 `dead_chamber_blocks_departure` 呼叫）：參與者以門板關門留下記錄之後，同一個 tick 另一位玩家按 Controller 開門，以及下一個 tick 參與者按 Controller 開門，都要照常收到門切換字句。另一位玩家是原生入場的 operator（人不在 B 世界；Controller 的互動不檢查玩家位置，實測受理）。
  - 審查：規格席窄審（`2bcaf71..eb2ed55`）✅，C0／I0／M3；品質席窄審 Changes requested（窄），C0／I1／M4 → 修正輪 1 → 同席窄審 Approved，C0／I0／M1，I-1 ADDRESSED（M8 SDD `t15/fix-h05-review-spec.md`、`t15/fix-h05-review-quality.md`）。Minor 都不改程式（改 production 要再走完整門檻；修正輪 1 窄審的 M-1 改了會換最終 code pin；都是 controller 的決定），記入「M8 已知限制與技術債」表；規格席 M-3 由修正輪 1 關閉。
- 整分支審查（plan Task 15 第 3 個核取框）：規格、品質兩席並行一輪，範圍 `acec10f..766a7e8`（72 筆；`src/main` 40 檔 +2929／−1035；當時的最終 code pin 候選），都是 Approved with minor，C0／I0：
  - 規格席（M8 SDD `t15/review-spec.md`）M2：V01～V24 都有實作與具名測試，斷言對得上條文原意；修訂節 R-1～R-5、E-3～E-6 符合使用者裁示；沒有未記錄的偏離或縮小驗收。plan 要求的「逐點讀碼確認 T3 追溯表中沒有測試能觀察的遷移點」有做：「有差別但沒有案能觀察」的 5 點（`efef17c` 的 CPM :1184、:1584、SSM :1315、複製點 SRM :602、CPM :1153）在 `766a7e8` 逐點讀碼，極性與複製方式都正確；其餘類別都有指定的 mutation 被殺；全庫掃描 `new HomeSessionRecord(` 沒有遺漏的複製點。M-1（T14 的結案紀錄還沒進 tracked 文件）已由 T14 結案文件 `59a1d03` 處理（它提到的第 8 列靜止見證已在技術債表）；M-2（16 MiB 下的實際候選上限約 3945 筆，spec 第 14 節寫 4096）記入技術債表並寫進 README，不改 spec（改 spec 要問使用者；controller 的決定）。V20 與 V17 (d)（`w10`、`w11`）的最終證據是下方的完整回歸。
  - 品質席（`t15/review-quality.md`）M4：M-1 投影艙出發在暫占之後被拒時每 20 tick 重做、玩家沒有提示、WARN 去重之後不再記；M-2 沒有量整筆 journal 寫入的耗時；M-3 `HomePassage` 2209 行、三種旅程以旗標在共用方法裡分支 34 處；M-4 production 留有只供測試的接點。都不改 production（會讓最終 code pin 的完整回歸重跑；controller 的決定），記入技術債表；M-1 另寫進 README 的已知限制。
  - 之後的四筆各自另有審查：`2bcaf71` 由 T14 修正輪 2 的同席窄審（C0／I0／M0）；`49234af`、`eb2ed55`（production）由 H05 的規格、品質兩席窄審（規格 C0／I0／M3；品質 C0／I1）；`531cf14`（修正輪 1）只由提出 I-1 的品質席窄審（C0／I0／M1，I-1 ADDRESSED，規格席 M-3 同時關閉；M7 加速規則：fix round 只由提出的那一席窄審）（見上方「H05」）；`eb2ed55` 的 diff 只在送出關門提示之後記下玩家與 tick、另加一個讀取方法，不碰 `HomeSessionRecord` 的複製點與 `selected()` 判斷（T15 文件審查讀 diff 核對），也就不碰 T3 追溯表的遷移點。plan 的字面是 `acec10f..<最終 pin>`，這樣涵蓋是 controller 的決定（plan 變更紀錄「T15 結案時的調整」）；plan 的第 3 個核取框因此不勾（本筆一席文件審查 I-1 之後，controller 依 plan 的從嚴慣例決定）。
  - T15 的讀碼清單（技術債表「沒有測試殺手、只靠讀碼的項目」那一列：T12 的 SOURCE 重做 WARN 與 T12A 已知沒有殺手的 7 項）：T15 沒有逐項另讀，留在表內。整分支兩席沒有逐項讀這份清單；相關的結論只有規格席判 spec 修訂 R-1 第 10 點（有人死或有實體被移除時記一則 INFO）符合，品質席判各段等待的 WARN 都有上限、每段只記一次（含 `TechnicalWait`、`sourceWait`）。
- 人工 smoke（plan 第 8 節；結果、證據與受控佈置逐列記在 [人工清單](../manual-acceptance/2026-12-06-m8-manual-smoke.md)）：使用者 2026-12-09 20:3x 原話「人工 smoke 由你代操作，繼續」；controller 的讀法是只限 M8 T15 這一輪（含 H05 修正之後的重驗），比照 M7 不列常駐規則。2026-12-09 20:38～21:50 以 `2bcaf71`（HEAD）代操作兩輪：輪次一單人開發 client（新建世界 `QC-M8-SP-20261209`）；輪次二 repo 外的 release dedicated 伺服器（release JAR SHA-256 `6E5A6DEE499933BFD5FB29854AECBF9DD4319CF2805723E02A54B1B5CF246AE7`，713 entries／665 classes，沒有 testmod；`mods` 只有 Fabric API 與 release JAR）加兩個開發 client。plan 的第 4 個核取框不勾：九列都有結果，但單人世界建在工作樹的 `run/`（gitignored），repo 外只有整份複本，與字面「世界放 repo 外」不同（本筆一席文件審查 M-3 之後，controller 比照 M7 T8 從嚴決定）。
  - H01～H03、H06～H09 PASS（H06 的外殼受保護、沒有損壞可修，「修好」這個動作本身沒有看到）。
  - H05 第一次 FAIL（見上方「H05」）；修正之後在 `eb2ed55` 重驗（22:13～22:17，開發 client、沿用原 H05 的世界；release JAR 重建為 SHA-256 `475FD0C179685CAABF711C974D53E74CFB304AD97259536A70FBD162C9DA4053`，只核內容、沒有載入跑）：按 Controller 關門兩輪，actionbar 都是「原艙已拆除，這座投影艙不能再出發。」，B 不出發、比較器 0，PASS。`531cf14` 只改 testmod，不影響 release JAR 的內容（推論）。
  - H04 未驗：後半「檢查失敗之後兩人都可以再選」已觀察到，前半做不出來（回家門的檢查在下一個伺服器 tick 內就結束，試了 9 次都沒有重疊；受理不寫 log，不記 FAIL），前半由 GameTest `M7ExploreCorridorGameTests.home_hold_rejects_others_with_message` 與原生第 3 列 `explore-home-select-pending` 的 `otherToldHomeSelecting` 涵蓋。
  - 證據在 repo 外 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-09-m8\`：`evidence-index.json`（550 檔）SHA-256 `9ED7C4F89A7BA4F12235D27DDDDF11C87A115470B508D96E8BAB161A39EDFB07`；重驗在 `h05-recheck\`，`evidence-index-h05-recheck.json`（150 檔）SHA-256 `D19CE276E8A02AB50E725F58A80A18B04E2A26FD75A43A38585A05F5000E93F2`；兩份都以 `verify_index.py` 核對 bad 0、missing 0。
  - 觀察（不在任何一列的範圍）：按 Controller 開門時截圖沒有 actionbar，修正前後相同（記入技術債表）；一般門旅程的出發、選門之後與收尾的伺服器 log 沿用回家旅程的字句（「HOME 入場已 checked ARMING（Entry=B）」等），已補進技術債表「一般門旅程改門失敗與收尾的部分 log 仍寫…」那一列。
- 完整回歸：`run-all-63cb81bd25b6449a9031f27d4e6bce8b`（`531cf14`，2026-12-10 07:36:21～09:58:13，2 時 22 分，沒有跨午夜）自然 `END ALL exit=0 HEAD=531cf14…`、`OUTER_EXIT=0`；`summary.json` SHA-256 `0D59B45D4AAA26BA7A797331694507FAA2E93BD7CC04988FA429AE5F6854EBE5`；`default=166/166`、`legacy=1/1`、`m5=60/60`、`m6=35/35`、`normal=13/13`、`junit=1338`（failures 0、errors 0、skipped 2）、`release=713entries/665classes`、`testmodHits=0`、`mainOnly=PASS`、`m3=4+5`、`recovery=25`、`m5collapse=69`（含 V17 (d) 的 `w10` 兩個 phase、`w11` 四個 phase）、`m6native=DIAGNOSTIC:2,FUNCTIONAL:25`、`m7native=COMPLETE:86`、`m7scale=PASS:15`、`m7game=Main:36,Corridor:36,Select:28,Passage:24,HomeDoor:23,Entry:23,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10`；原生 `M7_HOME_VERIFIED_COMPLETE PASS rows=86 phases=172 negativeChecks=826 selfTestSeconds=7.2`、`M6_NATIVE_VERIFIED PASS chains=9 phases=27 negativeChecks=482`。比 `b10f596` 那次（3 時 49 分）少約 1 時 27 分（推論：機器負載不同）。第一次 `t15-531cf14-1`（00:01:02 啟動）在 01:29 被 Windows Update 排程重開機中斷（System log 事件 1074：TrustedInstaller 啟動重新啟動，原因「作業系統：升級（計劃之中）」；`OUTER_EXIT=1073807364`，即 0x40010004），中斷前原生列都是 PASS、沒有 FAIL；原 root 與原判（中斷、未完成，不是 PASS）保留。這是環境中斷、不屬任何止損額度，以新 tag `t15-531cf14-2` 重跑同一 pin（controller 的決定，比照 M7 `c1bcd9b` 電腦重啟中斷後重跑）；重跑前核過沒有待重開機的更新。
- `m8-accept-check`：`m8-accept-check.ps1 -Rows 86 -Phases 172 -NegCount 826 -M7Game 'Main:36,Corridor:36,Select:28,Passage:24,HomeDoor:23,Entry:23,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10' -RecoveryPhases 25 -CollapsePhases 69 -JUnit 1338 -ExpectedHead 531cf14…`：正例 `ACCEPT_FAILS=0`、exit 0；舊值負控（`-Rows 64 -Phases 128 -NegCount 607`）`ACCEPT_FAILS=4 summary.m7native,native.rows,native.phases,native.negativeChecks`、exit 1。
- 交付負控：「漏 H 列」以收尾人工核對，人工清單 H01～H09 每列都有結果（H04 未驗，理由照實）；CI fixture：對 `run-all-63cb81bd…` 的十段（Main～ExploreTrip）各跑 `ci-rule-check.ps1` 的 M7 fixture 正例與 `-Mutation drop`（拿掉該段 XML 的第一個 testcase）：正例十段都是 `M7_CI_FIXTURE verdict=PASS`（各段 `M7_VERIFIED PASS` 的案數與 SUMMARY 相同），drop 十段都是 `verdict=FAIL`（`M7_GAME_SET`）；`Final` 正例（十段 root）PASS，少給 `ExploreTrip` root 時 FAIL（`M7_CI_SEGMENT_FINAL_PROOF：ExploreTrip root 缺席（.superpowers/m7-exploretrip）`）；22 個都如預期（M8 SDD `t15/negctl.ps1`、`t15/negctl.log`）。其他交付負控由既有 SelfTest 與 ci-rule fixture 涵蓋，不重做；「漏 H 列」由本筆人工清單核對（九列都有結果）。
- 同 SHA CI（`531cf14`）：run 48323375571（`531cf14`，push）attempt 1，12 個 job 全 success；aggregate `M7_HOME_AGGREGATE_COMPLETE PASS combination=doorState summaries=10 rows=86 phases=172 negativeChecks=926 selfTestSeconds=13.2`（SelfTest 在 120 秒內）；原生分片的執行 step：transfer 725、ordinary 771、restart-receipt 1674（約 28 分）、passable 950、corridor 1789（約 30 分）、sealed 1190 秒（都低於約 50 分回報線）；M7 Main 396、Corridor 347、Select 337、Passage 299、HomeDoor 348、Entry 339、EntryTrip 279、ExploreSelect 377、ExploreDoor 285、ExploreTrip 330、Scale 212 秒（都低於 450 秒回報線）；`m7-validation` Windows 約 64 分；windows-native 的原生 1336、normal 79、M5 348、M6 538 秒。Ubuntu 只照錄：`build`、`m7-validation` Ubuntu success（Ubuntu 未採計）
- 之前幾筆的 CI：`766a7e8` 的 CI 48293613700 attempt 1 failure（原判保留、不重跑；與 `b7a8a64` 同一原因，修正在其後的 `2bcaf71`）；`2bcaf71` 的 CI 48298436388 用掉一次單一 job 重跑（`windows-native`，有環境證據），attempt 2 全 success（都見「T14 結案（2026-12-09）」節）；`eb2ed55` 的 CI 48320920067 attempt 1 全 success（ExploreSelect 段 438 秒，450 秒回報線的 97%，沒有超過；同一份程式在 `59a1d03` 的 CI 是 305 秒，推論是 runner 快慢）；`59a1d03`（T14 結案文件）的 CI 48321887740 attempt 1 全 success。
- 額度與止損：`2bcaf71` 的 CI 單一 job 重跑已用（見上一點）；H05 的 RED、mutation 與 focused 沒有動用重跑額度（M8 SDD `progress.md` 的 T15 段沒有紀錄）；`531cf14` 的 AccessDenied（2 次）、變慢逾時（1 次）、M5 熔岩（1 次）與 CI 單一 job 重跑（1 次）都沒有動用；第一次完整回歸被作業系統更新重開機中斷，不屬任何額度（見上方「完整回歸」）。T15 期間沒有觸發停下回報的止損（`progress.md` 的 T15 段沒有停報紀錄）。
- plan：Task 15 的 6 個核取框勾 2 個，其餘 4 個在行末註明不勾的原因；結案說明寫在 Task 15 的「結案」；變更紀錄另加「T15 結案時的調整」。
- README（根目錄）：開頭加 M8 的狀態；「不可降版與存檔檔案」段加一句；「M7 正規回程」節標「M8 起」的出發規則（只看當站、不檢查 A）、走廊門位（其他門位是一般門）與提示（「原艙沒有供電」只在點回家門時、Controller 關門的提示不再被蓋掉、檢查逾時的重試、`entry_unverified` 的新字句），M7 的原意留在括號裡；新的「M8 連續穿越」節：從投影艙出發、走廊與一般門（以當站為準）、選門與 HOME 占住、前往下一個宇宙、留在這裡、回家、原艙被拆除之後（Dead Chamber）、投影艙第一次出現（佔到的玩家不分模式死亡、物品掉在艙內可以撿回、範圍內的生物與物品消失、沒有預警、只有粒子、不要停在艙的同座標）、存檔與降版（有 M8 列的存檔不能用 M7 版開）、給管理員（永久封存的解除、通道到期先封存）、已知限制與驗證。
- 人工清單：H01～H09 的「結果」欄依 M8 SDD `t15/smoke-results.md` 填入結果、日期與證據，「要驗什麼／怎麼做／應該看到」不改；狀態改成已執行（建立時的原文留在括號裡）；文末加「本輪實際操作」。
- 「M8 已知限制與技術債」表：本筆加 13 列，記入本表都是 controller 的決定（不是使用者裁示）；另更新六列：「經 Controller 方塊右鍵關門時…被蓋掉」那一列改成 T15 已修正，根目錄 README 那一列與兩列「T15 寫進 README」改成已寫進，「一般門旅程…log 仍寫…」那一列補人工 smoke 看到的出發、選門之後與收尾的字句，「沒有測試殺手、只靠讀碼的項目」那一列照實寫 T15 沒有逐項另讀。
- 本節文件審查：一席審查修正後可提交，C0／I2／M10（M8 SDD `docs-t15/review.md`）；I-1、I-2 與 M-1～M-10 都在本筆修正，第 3、4 框依審查改為不勾；不做複審（M7 加速規則，controller 的決定）

## T14 結案（2026-12-09）

狀態：T14（正式端到端與 `explore-trip` 族：spec V11、V16 的移動與結案窗口）以 code pin `2bcaf71040ab1ea09173d56eb11da2e49b444c62` 結案。T14 的五筆都只改測試、腳本與文件（`src/main` 沒有改）；`2bcaf71` 的父 `766a7e8` 是 T15 第一筆（只改 production 的註解），也在這個 pin 裡。依 plan 的門檻是一席審查＋定向＋同 SHA CI；T14 沒有完整回歸，T15 以最終 code pin 跑。

玩家看到的改變：沒有。T14 驗證兩件事（A＝原艙，B＝第一個投影艙，C＝從 B 經一般門到的宇宙裡的同艙投影，P1＝參與者）：
- 正式操作的連續穿越（spec V11，完成定義 (a) 的自動證明）：GameTest 與原生各一，都不以 fixture 建列——真紅石供電、玩家親手關門、真點門、越過膜。A 出發選新宇宙的門到 B（M5 旅程）→ 在 B 親手關門出發，點一般門（新宇宙）越膜到 C，看到到達提示（`m5.arrived_new`；B、C 都是新宇宙，提示相同）→ C 出發時的 Context 是 CATALOG(C)，EXISTING 候選都在出發時凍結的 pool 內（pool 含 B、不含 C）→ 在 C 親手關門出發、點回家門，選定之後的列是 RecordVersion 2 → 越膜回到 A 的同一個座標，看到 `home_arrived`。
- 停服或當機之後的恢復（spec V16 的移動與結案窗口；原生 8 列）：crash 的 JVM 在指定的窗口 halt，新的 JVM 開同一個世界，由正式的開服接手續做到終局。第 1～7 列以正式 journal 入口造 B 的一般門列（COLLAPSING，目的是新宇宙），由 HomePassage 真的推進到 READY，P1 從 B 走過膜到 C；這 7 列不分收尾原因，都在改 B 門之前上 B latch（`HomeClosure.converge`）（列名省略 `explore-` 前綴）：
  - B→C 跨越的三個存檔窗口：已原生移到 C、Crossed 還沒寫入時 crash，重啟後以 RESTART_CLOSED 收尾，P1 登入在 B、不補傳（`move-before-crossed`）；Crossed 已寫入、playerdata 還沒存時 crash，Crossed 保留、以 ALL_CROSSED 收尾，P1 依存下的 playerdata 登入在 B，不回拉、不補傳（`crossed-before-save`）；兩者都存下之後 crash，P1 登入在 C（`move-and-save`）。
  - 一般門列的收尾縫隙（M7 的 13 個結案 cut，只讀使用）：在 `before-close`、`after-door`、`after-publish`、`after-remove` crash，重啟之後從磁碟冪等續做到收尾：B 門是一般開門，收據只發佈一次（`after-publish` 走 verify-existing、收據 bytes 不變），P1 登入在 C、不回拉（`close-before-close`、`close-after-door`、`close-after-publish`、`close-after-remove`）。
  - V11 的原生版（`formal-continuous-trip`，列名沒有 `explore-` 前綴）：全程正式操作 A→B→C→A，在 HOME 列收尾的 `after-remove` halt；重啟之後 C 的 latch 讀自磁碟，P1 在 A 不出發。

還沒做完的：
- T15（收尾）：第一筆 `766a7e8`（`docs(m8): T12A 窄審的 production Javadoc`）已提交：只改 `ProjectionArrival`、`ProjectionWriter` 的註解（M8 SDD `t15/from-t12a.md` 的三項，不改行為），`javap -c -p -s` 去掉 LineNumberTable 之後 7 個 class 逐行相同，`CollapseServiceTest` 29／29、`M7ExploreArrivalTest` 2／2。整分支規格、品質兩席審查（範圍 `acec10f..766a7e8`）都是 Approved with minor，C0／I0（規格 M2、品質 M4；M8 SDD `t15/review-spec.md`、`t15/review-quality.md`），Minor 由 T15 的文件處理；`2bcaf71` 由 T14 修正輪 2 的同席窄審涵蓋。人工 smoke 依使用者 2026-12-09 20:3x 原話「人工 smoke 由你代操作，繼續」以 `2bcaf71` 的 release JAR（SHA-256 `6E5A6DEE…6AE7`）代操作，證據在 repo 外 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-09-m8\`（`evidence-index.json` SHA-256 `9ED7C4F8…FB07`；結果整理在 M8 SDD `t15/smoke-results.md`）：H01～H03、H06～H09 PASS；H04 未驗——後半「檢查失敗之後兩人都能再選」已觀察到，前半做不出（HOME 檢查在一個 tick 內完成，做不出「已有人在選回家門」；自動測試有涵蓋）；H05 FAIL（原艙拆除後在 B 按 Controller 關門，Dead Chamber 提示被門切換字句蓋掉）。controller 判定 H05 是 production bug、在權限內修（不改 spec、不改字句；controller 的決定，不是使用者裁示），走 production 完整門檻與兩席窄審：RED `49234af`、修正 `eb2ed55` 已提交（M8 SDD `t15/fix-h05.md`）；修正的審查、H05 重驗與 tracked 人工清單的結果（目前仍是「未執行」）由 T15 結案文件記錄。之後以最終 code pin 跑完整回歸（M8 SDD `tools/start-full.ps1` 的跨午夜守門 275 分）與 `m8-accept-check.ps1`，最後是結案文件（一個起草加一席審查）。main ff-only、tag `m8`、工作樹退役各自另問使用者。
- V17 (d) 的跨 JVM 見證（M5 原生鏈 `w10`、`w11`）只在完整回歸跑：上一次是 `b10f596` 的 `run-all-b062fbe2…`（M8 build，PASS）；T15 以最終 code pin 再跑一次（見「T13 結案（2026-12-09）」節的「V17」）。
- 試玩版、main 合併、tag `m8`、工作樹退役：各自另問使用者（同 T12A 結案節）。人工代操作已獲使用者 2026-12-09 20:3x 同意（見上方 T15 那一點）；controller 的讀法是只限 M8 T15 這一輪（含 H05 修正之後的重驗），比照 M7 不列常駐規則。

- 內容：五筆（三筆加修正輪兩筆）。`eb0abe2..b681183` 四筆，合計 16 檔 +2410／−486；`2bcaf71` 一筆（父是 `766a7e8`），2 檔 +17／−5，都在那 16 檔內。沒有加 mixin、相依或設定。
  - `5c593c7`（`test(m8): T13 審查 Minor`，Step 0，6 檔）：T13 審查的 M-3～M-7 與 Step 0 `41446d7` 補審的 S0-M-1～S0-M-3（M8 SDD `t14/step0-from-t13.md`）。規劃期的句子改成實測結果（V17 (c) 的兩個原因、(d) 沒有試做、驗證 README 三處）；失敗訊息與 receipt 不帶列全文，runner 的 explore 列判定拆成具名條件（M-4）；第 6 列「被擋下的是移除的寫出」的見證：先試 StackWalker 不可行（flush 探針不經過 checkpoint 的原生存檔），改核「故障命中的增量＝移除 flush 次數、原生存檔的 ERROR 數不變」，探針只記錄、不把例外丟回 production（M-5）；第 13 列的 RETURNING 改看磁碟，並要求在登入之前（M-6）；第 3 列的 `rootUntouched` 只寫明時序假設、不改判定（M-7，controller 的決定）；清場前先 `Clearable.clear`（S0-M-1：M5 的 `clearEntities` 與 V23 的 `clearSite`）、prepare_new 加「真的有實體要清」的對照（S0-M-2：裝鑽石的箱子礦車，`controlEntitySpawned`、`controlEntityCleared`）、逾時訊息分辨 hits=0 與讀回慢（S0-M-3）。
  - `3f51701`（`test(m8): explore 族共用的 runner 狀態抽出`，2 檔）：D2 (a)（controller 2026-12-09 的備稿裁示）。`M7ExplorePhases.Run` 的共用欄位與方法（halt 與 final receipt、checkpoint、登入、`brief()`、`diskFacts`、`doorCell` 等）搬到新的 package-private `M7ExploreRunBase.java`（465 行），`M7ExplorePhases.Run` 與 T14 的 `M7ExploreTripPhases.Run` 都繼承它，T14 的 8 列沒有再複製第三份。只搬移：審查以 `git show 3f51701` 的刪除行對 base 全文做多重集合比對，只差兩行欄位宣告拆開、`this.config = config` 移進 base 建構子，以及 base 的 package、import、Javadoc。
  - `b7a8a64`（`test(m8): explore-trip 族與 V11 正式 A→B→C→A`，11 檔）：新增 `M7ExploreTripPhases.java`（8 列）與人工清單 `docs/manual-acceptance/2026-12-06-m8-manual-smoke.md`；改 `M7HomeEntryTripGameTests.java`（V11 GT；它的 `enterB` 的「A 重新供電」改成只有沒電時才扳拉桿，只有本案一個呼叫者）、`M7HomeCorridorGameTests.java`（`HomeEntry` 加一個正式建構子：不寫投影、不建列，B 門由系統關上、紅石塊供電，比照原建構子；不是 T4 檔）、`M7HomeProbe.java`（分派一行）、T4 檔 `M7HomeClosurePhases.java`（只在 `rows()` 加一行，依 plan Q1）、`m7-home-probe.ps1`、`m7-inventory.json`、`run-all.ps1`、`.github/workflows/build.yml`、驗證 README（explore-trip 族一節、兩段管理員說明、常數）。
  - `b681183`（`test(m8): T14 審查修正`，5 檔 +50／−21）：修正輪 1，見下方「審查」。
  - `2bcaf71`（`test(m8): V11 一般門 READY 的等待上限`，`M7HomeEntryTripGameTests.java`、`M7ExploreTripPhases.java` 2 檔 +17／−5；code pin）：修正輪 2，見下方「審查」。
- 測試：原生 explore-trip 族 8 列（`windows.native` 78 → 86 列、156 → 172 phase）；族負控 P_t 9（終局只有 REMOVED 一種 1 個、每列 1 個列專屬）；GameTest 不增（V11 延伸既有案 `M7HomeEntryTripGameTests.formal_projection_trip_uses_real_controls`，`EntryTrip` 段仍 14 案，只在 Windows）；JUnit 不增。CI 的 `restart-receipt` 原生分片多跑 `-Family explore-trip`（restart 4＋receipt 4＋entry 1＋explore-trip 8＝17 列，不新增 job 或 step）。
- V11 GT：既有的對照段之後，正式的 M5 旅程 A→B（拉桿供電、玩家親手開關門、358 扇門發佈之後以原生互動點 NEW 門、RESOLVE、返還、PASSAGE_READY、越過中線到 B；B 是那趟旅程物化並投影的宇宙）→ 留在 A 的人（原生入場的 operator）親手關 A 門（斷言 `A_RESET`）→ 在 B 親手關門出發，點一般門（NEW）→ 回 B → READY（1200 tick 內，與同一案 M5 段的 NEW 準備共用上限；修正輪 2）→ 越膜到 C（淡入與 title、沒有 actionbar）→ C 的 Context＝CATALOG(C)、EXISTING 都在 pool 內且不是 C、pool 含 B、EXISTING 至少一筆 → 在 C 親手關門出發（SUPERPOSITION 時比較器 C 11、A 11）→ 走廊恰一扇回家門（`UNIQUE_HOME_DOOR`）→ 點回家門（只核受理）→ 回 C（`selectedBy`＝點門者；選定之後的列是 RecordVersion 2）→ READY（200 tick 內，比較器 C 15、A 11）→ 越膜回 A 同 XYZ（`home_arrived`）→ 收尾（600 tick 內，C 的 presence 與 C、A 的來源票都已釋放）→ 原有的 `homeReentry`。A→B→A 原有各步的等待上限沒有改；新段比照既有寫法（HOME 列 READY 200、比較器 45、返還 900、收尾 600；一般門段等新宇宙 C 準備好 1200；正式 M5 段沿原生 `formal-home-trip` 的 600／1200／40）。這一案用掉的 tick（`M8_T14_V11_TICKS`）：328（batch 定向）、310（`EntryTrip` 整段，工作樹）、293（`b7a8a64` 的 `EntryTrip` 段）、334（修正輪 1 的 batch 定向）、308（`b681183` 的 `EntryTrip` 段）、335 與 308（修正輪 2 的 batch 定向兩次）、310（`2bcaf71` 的 `EntryTrip` 段）；CI：997（`2bcaf71` 的 CI 48298436388，`m7-entrytrip-Windows` artifact 的 `runtime-full.log`）。從 C 出發之後的步驟（`c_ticking` 起）在 `b7a8a64` 的 CI 停在 `general_ready`、沒有跑到；`2bcaf71` 的同 SHA CI 第一次跑完並通過（見下方「同 SHA CI」）。
- V11 原生（`formal-continuous-trip`）：沿 M7 T7-4 的 `formal-home-trip`，全程正式操作，ALL_CROSSED 收尾之後在 HOME 列的 `after-remove` halt。crash 的事件序列是 `a-arrived-b`、`b-departed`、`general-selected`、`ready-committed`、`arrived-c`、`c-departed`、`home-selected`、`home-arrived` 加 HOME 列的 13 個 cut（一般門列的 13 個 cut 另記在 `generalCuts`）；halt 當下 P1 與 playerdata 都在 A、B 與 C 都上 latch、HOME 收據 RecordVersion 2。另核 358 扇門都發佈之後才點門、候選處理完之後才核 pool、B 與 C 門開著時不出發（草稿審查 M-5）。等新宇宙準備好（A→B、B→C）的上限是 2400（沿 T13 explore 族原生列）；HOME 列返還之後到 READY 的 `homeReady` 是 1200（修正輪 2 由 2400 收緊，對照 M7）。reopen 沒有事件，C 的 latch 讀自磁碟（`cLatchFromDisk`）。EXISTING 候選的筆數每次執行不同：原生第 8 列 `-Only` 開發 run `m7-home-run-664e651e113a` 53 筆、86 列 `m7-home-run-4910a7bdff2b` 64 筆、`b681183` 的 `-Only` `m7-home-run-bc2ef1a8abf6` 70 筆（pool 都是 1 個宇宙）；GT 在修正輪的 batch 定向（`gate-m8-t14-f1-v11-5185669a…`）76 筆（pool 1 個宇宙）、`b681183` 的 `EntryTrip` 段（`m8-t14-entrytrip-b6811830`）63 筆（pool 3 個宇宙）；修正輪 2 的 `2bcaf71`：原生 `-Only` `m7-home-run-a8318fd21adf` 76 筆，GT 的 `EntryTrip` 段（`m8-t14-entrytrip-2bcaf710`）67 筆（pool 3 個宇宙）、batch 定向兩次 70、71 筆（pool 1 個宇宙）；`2bcaf71` 的 CI（48298436388）的 `EntryTrip` 段 74 筆（pool 3 個宇宙）。「EXISTING 至少一筆」依賴候選抽樣，理論上可能 0 筆而假失敗；pool 含 B、候選數百筆，機率可忽略（實作報告，兩處的註解有寫；記入「M8 已知限制與技術債」表）。
- 與 plan 字面的偏離（controller 的決定，不是使用者裁示）：
  - commit 分成三筆加修正輪兩筆（plan 寫一筆 `test(m8): 正式端到端與 explore-trip 族`）；多了 `M7ExploreRunBase.java` 與 `M7HomeCorridorGameTests.java` 兩個檔（見上方「內容」）。
  - V11 GT 的 `tickLimit` 維持 4000：D5（controller 2026-12-09 的備稿裁示，不是使用者裁示）的字面是「V11 GT 延伸後總 tickLimit＝實測最長 ×1.5」（M8 SDD `progress.md` 的「Ruling（T14 備稿）」）；本機實測最長 335 tick（修正輪 2 的 batch 定向；×1.5＝502.5），照字面改成約 500 等於收緊。修正輪 2 的同席窄審指出 CI 上的 tick 數約為本機的 6 倍（`m5_ready` 本機 33、CI 215），V11 整案在 `2bcaf71` 的 CI 實測 997 tick（窄審原本估約 1000～2000），照字面改成約 500 必然失敗；維持 4000 不是放寬，是 controller 接受的偏離（審查 M-6），已告知使用者（2026-12-09 20:0x，controller 在對話中告知）。
  - V11 GT 加「留在 A 的人親手關 A 門」一步：M5 旅程的終局把 A 門交還一般開門並對 A 上 latch（M7 spec v1.6 的 A 上鎖事件 1、2），`homeTrip` 的前提（A 門關、沒有 latch）不成立。玩家親手關門清除 latch，A 艙內沒有人、不出發；之後 `ARRIVAL_A_NOT_LATCHED` 仍要求 HOME 到達之後 A 有 latch，審查判斷這讓「回到 A 才上 latch」的檢查有了辨識力。
  - 「C 出發後點 HOME 的列是 RecordVersion 2」：HOME 選定是非同步的（點門只記下請求、回 CONSUME，之後的 tick 才 checked 提交），點門當下只核受理（原生 `homeSelectRequested`、GT `requireAccepted`），RecordVersion 2 在選定 checked 之後核（原生 `homeSelectedRv2`、GT `HOME_SELECTED_RV2`；草稿審查 I-1）。
  - 「EXISTING pool 可含 B」：兩案都比字面嚴（見上方「V11 原生」與「V11 GT」；草稿審查 I-4、審查 M-1）。
  - 第 8 列 reopen 的 `originalPlayerStill`、`noNewSid` 只是靜止見證（審查 M-4）：reopen 時 P1 在 A 的門口、C 沒有人，不論 C 的 latch 是否生效都不會有新 SID。C latch 的狀態由 `cLatchFromDisk` 驗，效果由 `formal-home-trip` 與 GT 的 `homeReentry` 驗；要有辨識力得讓 P1 走進 C 艙並改 runner 的終局世界契約，所以不改判定，寫在 `quiet()` 的 Javadoc 與驗證 README 的逐列表，並記入「M8 已知限制與技術債」表。
  - 單列 `-Only` 合併成三次跑（plan 寫每列一步）；都在 `3f51701` 加未提交的本體上，只當開發證據，乾淨 pin 的證據是 S12。
  - 只搬移的限制：`M7ExploreRunBase` 的 `committed()`、`destinationId()` 失敗訊息仍帶「M8_T13」字樣，T14 的 fixture 失敗時也會印（實作報告；沒有改，記入「M8 已知限制與技術債」表）。
- 定向驗證（S12、S13 在 `b7a8a64`、`b681183` 或 `2bcaf71` 的乾淨工作樹上跑；summary、phase receipt 與 gate root 在 `.superpowers/verification/`，log 在 M8 SDD `t14/impl/logs/`）：
  - Step 0：M5 GameTest 兩個 batch（`m5_universe_prepare_unconfirmed`、`m5_universe_prepare_new`）2／2（`gate-m8-t14-s0-m5-d42ec8f2…`，套用 Step 0、還沒提交的工作樹）；mutation m27、m28 以原 marker（`recordedWithOnlyTheDead`、`quietArrivalNotRecorded`）殺掉、逐位元還原（`s0-mut.out`）；`5c593c7` 的 `-Family explore`（`m7-home-run-80837312b341`，458.0 秒）＋SelfTest：`M7_HOME_VERIFIED_SHARD PASS rows=13／78 phases=26 negativeChecks=136`。
  - helper 抽出：`3f51701` 的 `-Family explore`（`m7-home-run-9fc604bb47c2`，463.6 秒）＋SelfTest 同上（13 列、負控 136 不變）。
  - 8 列 `-Only`：第一次都 PASS（`m7-home-run-5f689c17d76b`、`m7-home-run-dc99baba3310`、`m7-home-run-664e651e113a`；開發證據）。
  - `-Family explore-trip` 兩輪（`b7a8a64`）：`m7-home-run-f916b36a6c14`（290.2 秒）、`m7-home-run-58ea8f92be96`（289.8 秒），都是 `M7_HOME_VERIFIED_SHARD PASS rows=8／86 phases=16 negativeChecks=88`（SelfTest 0.7／0.6 秒）。
  - 全部 86 列（`b7a8a64`，`m7-home-run-4910a7bdff2b`，3013.7 秒，約 50 分，沒有跨午夜）：`M7_HOME_VERIFIED_COMPLETE PASS rows=86 phases=172 negativeChecks=826 selfTestSeconds=10.5 selection=all HEAD=b7a8a64…`。explore-trip 8 列合計 293.3 秒（每列 33.7～38.8 秒），explore 13 列 460.8 秒。
  - S13：在同一個 pwsh 收 `-VerifySummary … -ExpectedHead b7a8a64 -RequireComplete` 的輸出，套 `run-all.ps1` :62、:313 的 regex，各恰一行（`full1-s15.log`）。
  - `EntryTrip` 段：`b7a8a64` 的 `M7_VERIFIED PASS platform=Windows segment=EntryTrip junit=0 gametest=14`（`m8-t14-entrytrip-b7a8a648`，90 秒）與 `b681183` 的同樣 PASS（`m8-t14-entrytrip-b6811830`，91 秒），`-VerifyOnly -SelfTest` 都 PASS。
  - 修正輪 1（`b681183`）：`-Only formal-continuous-trip`（`m7-home-run-bc2ef1a8abf6`）PASS；`-Family explore-trip` 一輪（`m7-home-run-df901fa0bd9c`，290.9 秒）＋SelfTest `rows=8／86 phases=16 negativeChecks=88`（`f1-family-verify.log`）；`EntryTrip` 段見上。依 controller 的指示沒有重跑 86 列（同 SHA CI 跑全部分片）。
  - 修正輪 2（`2bcaf71`）：`EntryTrip` 段 `M7_VERIFIED PASS platform=Windows segment=EntryTrip junit=0 gametest=14 … HEAD=2bcaf71…`，`-VerifyOnly -SelfTest` 同樣 PASS（`m8-t14-entrytrip-2bcaf710`，88 秒；`general_ready` 用 35／1200 tick）；V11 batch 定向兩次都 PASS（`gate-m8-t14-f2-v11-1-8d54708e…`、`gate-m8-t14-f2-v11-2-2953a547…`）；`-Only formal-continuous-trip`（`m7-home-run-a8318fd21adf`）crash HALT、reopen PASS。只改兩個等待上限，也沒有重跑 86 列。
  - 本機沒有重跑、由同 SHA CI 涵蓋的：`ExploreTrip` 段（V23 `clearSite` 的 `Clearable.clear`，S0-M-1）、`Entry` 段（`M7ExploreDepartureGameTests` 只改 Javadoc）、M5 GameTest 兩個 batch 以外的案；`M7HomeCorridorGameTests.HomeEntry` 只加一個建構子（舊建構子一字未改，審查第 1 節），本機只有 `EntryTrip` 段經過它。
- 保留原判的 FAIL（原 root 與原判都不改）：
  - `b7a8a64` 的同 SHA CI：run 48288228279（push）attempt 1 failure（原判保留、不重跑）：唯一失敗的 job 是 `m7-validation` 的 Windows job，失敗的是 `EntryTrip` 段唯一失敗案 V11 GT `formal_projection_trip_uses_real_controls`（`GENERAL_READY_NOT_REACHED`：一般門段等新宇宙 C 準備好只給 200 tick，同一 run 的 M5 A→B 段 NEW 準備用了 215 tick）；其他 11 個 job success（含 restart-receipt 分片的 explore-trip 與 corridor 分片）。原因是 T14 新段的等待上限選錯，不是環境偶發；controller 決定修測試（修正輪 2 `2bcaf71`），不用 CI 單一 job 重跑。
  - `766a7e8`（T15 第一筆）的同 SHA CI：run 48293613700 attempt 1 failure，與 `b7a8a64` 同一原因（`EntryTrip` 段 V11 GT `GENERAL_READY_NOT_REACHED`；修正在其後的 `2bcaf71`），不重跑（見下方「額度」）。
  - `2bcaf71` 的同 SHA CI：run 48298436388 attempt 1 的 `windows-native` failure（M5 9 案逾時與連帶的 `M6_SCOPE_MISMATCH`），依 CI 單一 job 重跑規則重跑一次、attempt 2 success（見下方「同 SHA CI」與「額度」）。
  - `gate-m8-t14-v11a-c6feaf0b…`（V11 GT 前段改寫後的第一次 batch 定向）：`M5_PREMATURE`。對照段返還之後門是關的，先供電就出發（艙內有人、有藥效）；改成先親手開門再供電。
  - `gate-m8-t14-v11b-dd0dde00…`：`M7_T73_PRECONDITION`（跨越之前 A 門關著、A 沒有 latch）；改成由留在 A 的人親手關 A 門（見上方偏離）。
  - 另外：batch 定向（`gate-m8-t14-v11c-…`、`-v11d-…`、修正輪的 `gate-m8-t14-f1-v11-…`）的 gate 都以 `M7_GAME_SEGMENT_CLASS_MISSING` 結束——只跑這一個 batch，段的精確集合核對一定不符；這一案以 XML 判讀是 PASS，不當段的 PASS。修正輪的 `-Family explore-trip`（`m7-home-run-df901fa0bd9c`）之後自動接的驗證，因為 log 名與 `EntryTrip` 段的撞名被工具拒絕、沒有執行，之後另以 `f1-family-verify` 對同一份 summary 驗證；審查判斷證據鏈沒有斷。
- 審查：
  - 草稿一席（實作開工前；M8 SDD `t14/draft-review.md`）：修正後可實作，C0／I4／M9。I-1 HOME 選定是非同步的，點門當下斷言 RecordVersion 2 必然失敗；I-2 GT 的回家段改由 C 出發之後，既有斷言被放寬或變成空檢（READY 等待 200 → 1200、A 的比較器、只看 B／A 的收尾檢查、`selectedBy`）；I-3 GT 前段的 B 是 fixture，不是正式的 M5 A→B；I-4 `existingPoolLegal` 在兩案都恆真。controller 的處置：I-1、I-4 照改（原生第 8 列另核 pool 含 B）；I-2 不放寬，另寫 C 版 helper 保留原條件；I-3 不接受為偏離——spec V11（`b681183` 的 spec :693）明文「Windows GT＋Windows 原生（各一）」「正式操作 A→B→C→A：不以 fixture 建列」，接受等於縮小驗收、要問使用者——改寫 GT 前段；Minor 全改；不做草稿複審，修完直接實作（M7 加速規則，T14 的正式一席審查涵蓋）。
  - 實作一席（`eb0abe2..b7a8a64`；M8 SDD `t14/review.md`）：Changes required，C0／I1／M6。綁定界線都守住（`src/main` 0 行，沒有新 mixin、相依或設定，T4 檔只有 `rows()` 一行，`3f51701` 經機械比對是純搬移）；草稿審查 I-1、I-3、I-4 關閉，I-2 列名的四項都保留；8 列的 crash／reopen 斷言逐列核過（第 4～7 列 halt 當下各自可區分；第 8 列 reopen 的兩個見證見 M-4）；runner 與 Java 的事件序列逐列相同，常數在 runner、run-all、build.yml、inventory 之間一致。I-1：V11 GT 改由 C 點回家門之後，原 `selectAndReturn` 的 `assertSingleHomeDoor`（`UNIQUE_HOME_DOOR`：恰一扇 25 格回家門、其他 bulkhead 恰為入口正門與候選門位）沒有搬進 C 版，等於放寬既有斷言。M-1 EXISTING 為 0 筆時 pool 判定恆真；M-2 驗證 README、註解的舊數字與舊清單；M-3「不能降版」說明把 RecordVersion 3 寫成「一般門列」（應為 M8 列）；M-4 第 8 列 reopen 的兩個見證辨識力弱；M-5 EntryTrip 段的 CI 外推低於既有實測；M-6 tickLimit 維持 4000 與 D5 字面不同。
  - 修正輪 1 `b681183`（`build.yml`、驗證 README、`run-all.ps1`、`M7ExploreTripPhases.java`、`M7HomeEntryTripGameTests.java`）：I-1 補回 `UNIQUE_HOME_DOOR`（controller 不接受拿掉：違反不放寬既有斷言），另依審查第 3 節的提醒加 C 出發 SUPERPOSITION 時的比較器（C 11、A 11，45 tick，比照 B 出發）；M-1 兩處加「EXISTING 至少一筆」，GT 另核 pool 含 B；M-2、M-3 照改；M-4 不改判定、寫明（見上方偏離）；M-5、M-6 記在本節。同席窄審：Approved，C0／I0／M0；新加的 C 出發比較器有依據（M7 spec「其他端 busy 為 11」，與 B 出發的既有斷言同一種寫法），偶發風險低。
  - 修正輪 2 `2bcaf71`：`b7a8a64` 的同 SHA CI 48288228279 在 `EntryTrip` 段以 `GENERAL_READY_NOT_REACHED` 失敗：V11 GT 的一般門段等新宇宙 C 準備好只給 200 tick（比照的是 HOME 列 READY 的 200，選錯），CI log 顯示逾時當下 C 的 PREPARE 仍在預載、沒有錯誤或 WARN，同一 run 的 M5 A→B 段 NEW 準備用了 215 tick。改法是把 GT 的 `general_ready` 由 200 改成 `NEW_UNIVERSE_READY_TICKS` 1200（與同一案 M5 段的 `m5_resolved`、`m5_ready` 共用，值不變），原生第 8 列的 `homeReady` 由 2400 收緊為 `HOME_READY_TICKS` 1200（對照 M7 `formal-home-trip` 與 transfer 族；同一 run 的 restart-receipt 分片上最多用 37 tick）。這是 T14 新段的等待上限選錯，不是環境偶發；controller 決定修測試、不用 CI 單一 job 重跑。同席窄審（M8 SDD `t14/review.md` 末節）：Approved，C0／I0／M0；失敗原因有 CI log 支持（等待上限選錯、預載仍在進行，不是卡住；同一 run 的原生第 8 列 NEW 準備約 185 tick），1200 有依據，既有斷言與時限都沒有放寬（HOME 列的 `readyAt` 200、`returnedTo` 900、`releasedAt` 600 不變），原生 `homeReady` 收緊之後在 CI 實測上有 30 倍以上餘裕。「再等一下就會完成」是由兩個同條件對照推得，不是直接觀測，`2bcaf71` 的同 SHA CI 給直接證據：`general_ready` 用 291／1200 tick（舊上限 200 在這台同樣不夠）。`b681183` 的 CI 48292778811 以同一個 200 上限通過（較快的 runner，`EntryTrip` 段 223 秒），說明這個上限在慢 runner 才會不夠。
- 同 SHA CI（`2bcaf71`，T14 的 code pin）：run 48298436388（`2bcaf71`，push）：attempt 1 唯一失敗的 job 是 `windows-native`（原判保留）——「原生 M5 GameTest」9 案在 tick 407 等不到 PASSAGE_READY 或封存而逾時，連帶「M6 JUnit 與獨立 GameTest」`M6_SCOPE_MISMATCH（m5）：expected=60 actual=60 缺 [] 多 []`（M6 35／35 本身通過）；環境證據：M5 段的伺服器 log `Can't keep up! … 84 ticks behind`、M6 段 579 ticks behind 與 `tps=12.3`；`2bcaf71` 沒有改 M5，同一份 M5 測試在 `b7a8a64`、`b681183`、`766a7e8` 的 CI 都通過。依 CI 單一 job 重跑規則只重跑 `windows-native` 一次，attempt 2 success（原生 1104、M5 407、M6 577 秒），12 個 job 全 success。aggregate `M7_HOME_AGGREGATE_COMPLETE PASS combination=doorState summaries=10 rows=86 phases=172 negativeChecks=926 selfTestSeconds=12.9`（SelfTest 在 120 秒內）；explore-trip 分片 `rows=8／86 phases=16 negativeChecks=88`；restart-receipt 原生分片執行 step 1739 秒（約 29 分）、corridor 2176 秒（約 36 分）；M7 Main 412、Corridor 365、Select 351、Passage 315、HomeDoor 419、Entry 376、EntryTrip 294、ExploreSelect 393、ExploreDoor 307、ExploreTrip 344、Scale 211 秒（都低於 450 秒回報線）；`m7-validation` Windows 約 68 分。V11 GT 從 C 出發之後的步驟這次第一次在 CI 上跑完並通過（`m7-entrytrip-Windows` artifact 的 `runtime-full.log`：整案 997 tick；`general_ready` 291／1200、`m5_ready` 374／1200；C 出發之後 `c_ticking` 0／200、`c/superposition` 21／400、`c_comparators` 14／45、`returned` 11／900、HOME `ready` 1／200、`arrived/released` 1／600；EXISTING 74 筆，pool 3 個宇宙）。
- CI 外推：`restart-receipt` 原生分片（17 列）實作報告以本機秒數外推約 15～27 分（備稿以估計的本機秒數外推約 21～38 分），執行 step 上限 60 分，`2bcaf71` 的 CI 實測約 29 分（1739 秒）；超過約 50 分先報使用者。`EntryTrip` 段：實作報告以本機比值外推約 200～260 秒，審查 M-5 指出低於既有實測，改用 CI 實測（286 秒，run 48256328000；269 秒，run 48192038626）加這一案的增量，估約 290～330 秒，低於 450 秒回報線；`2bcaf71` 的 CI 實測是 294 秒。
- 上一筆文件的同 SHA CI：`eb0abe2`（T13 結案文件）的 run 48269549760（push）attempt 1，12 個 job 全 success；corridor 原生分片的執行 step 1760 秒（約 29 分，比 `1e18bc3` 的 2508 秒快）。`b7a8a64` 的 CI 48288228279 見上方「保留原判的 FAIL」。
- 額度：本機的定向驗證沒有遇到 AccessDenied，沒有動用任何重跑額度（實作報告）；CI 單一 job 重跑：`b7a8a64` 的 CI 48288228279 失敗不是環境偶發，沒有使用（controller 的決定，修測試）；`b681183` 的 CI 48292778811 是 attempt 1 全 success；`766a7e8` 的 CI 48293613700 attempt 1 failure（原判保留、不重跑），與 `b7a8a64` 同一原因（EntryTrip 段 V11 GT `GENERAL_READY_NOT_REACHED`，修正在其後的 `2bcaf71`）；`2bcaf71` 的 CI 48298436388 用掉一次單一 job 重跑（`windows-native`，有環境證據，attempt 2 success）。T14 沒有完整回歸。
- 預期值（T14 之後；T15 的完整回歸以實測為準）：`windows.native` 86 列、172 phase（`m7native=COMPLETE:86`）；原生負控單份完整 826（實測）、門態十份彙總 926（CI 跑這組，見上方「同 SHA CI」）、family 八份 906（推算，未驗：CI 只跑門態組合，本機 run-all 不產生分片）、`-Family explore-trip` 分片 88（實測）；其他分片不變（explore 136、corridor 127、restart 58、receipt 54、transfer 106、entry 37、門態分片各 119）；`portable.junit` 183、`windows.gametest` 178（不變）；`-M7Game` 不變（`Main:36,Corridor:36,Select:28,Passage:24,HomeDoor:23,Entry:23,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10`，`EntryTrip` 仍 14 案）；完整回歸的 JUnit 1338（T13 之後的推算；T14 沒有改 JUnit；T15 實測）。驗證 README 的 `m8-accept-check` 範例行已是這組值（`-JUnit` 仍寫 `<JUnit 總數>`）。
- plan：Task 14 的 7 個核取框依具名證據全勾；結案說明寫在 Task 14 的「結案」；變更紀錄另加「T14 結案時的調整」。
- 人工清單：`docs/manual-acceptance/2026-12-06-m8-manual-smoke.md` 的 H01～H09 依 plan 第 8 節寫成「要驗什麼／怎麼做／應該看到」（白話），狀態都是「未執行」；寫明執行前另獲代操作授權、只用新建的專用測試世界、證據放 repo 外。執行在 T15：使用者 2026-12-09 20:3x 已同意由 Claude 代操作（結果見上方 T15 那一點；tracked 清單的結果由 T15 結案文件填入，目前仍是「未執行」）。
- 驗證 README（`scripts/verification/README.md`）：T14 在 `5c593c7`（Step 0 的三處）、`b7a8a64`（explore-trip 族一節與逐列表、兩段管理員說明、86 列的常數與負控數）、`b681183`（審查 M-2、M-3）已改；本筆不改。
- 「M8 已知限制與技術債」表本筆加四列，都是「腳本與測試整理」，記入本表是 controller 的決定（不是使用者裁示）：`M7HomeEntryTripGameTests`（`2bcaf71`）:867 的註解與 :83-84 的 Javadoc 對 tickLimit 的說法不一致（Javadoc 的實測最長 334 也比最新的 335 少 1）；`M7ExploreRunBase` 的失敗訊息帶「M8_T13」字樣；第 8 列 reopen 的 `originalPlayerStill`、`noNewSid` 只是靜止見證（審查 M-4）；GT 的「EXISTING 至少一筆」理論上可能假失敗。
- 本節文件審查：一席審查修正後可提交，C0／I2／M6（M8 SDD `docs-t14/review.md`）：I-1（V11 GT 在 `2bcaf71` 的 CI 已跑完，補實測）、I-2（人工代操作已獲同意，拿掉「另問」並寫出 controller 的讀法）與 M-1～M-6 都在本筆修正；不做複審（M7 加速規則，controller 的決定）

## T13 結案（2026-12-09）

狀態：T13（跨 JVM 的 `explore` 族與舊資料：spec V16 的狀態窗口、V17）以 code pin `1e18bc33b3194a71f3701eb60c40fb9796a77120` 結案。只改測試與腳本（`src/main` 沒有改），依 plan 的門檻是一席審查＋定向＋同 SHA CI；T13 沒有完整回歸，T15 以最終 code pin 跑。

玩家看到的改變：沒有。T13 以原生列驗證停服或當機之後的恢復：crash 的 JVM 在指定的窗口 halt，新的 JVM 開同一個世界，由正式的開服接手續做到終局。13 列如下（列名省略 `explore-` 前綴）：
- 選門：一般門選擇的寫出結果不明時 crash，重啟後載入磁碟上已選定的列，保留選擇、回到 B，以 crash 時記下的目的地提交塌縮（`select-moved`）；crash 前另發生一次原生存檔時，之後的點門都失敗，重啟之後照上一列續做（`select-moved-saved`）；HOME 選擇邊還沒確認時 crash，重啟後照 M7 續行，列一直是 RecordVersion 2（`home-select-pending`）。
- 已選一般門：返還途中重啟，選擇與目的地保留，晚登入的參與者照常返還（`selected-returning`）；DORMANT 重啟後要進艙才提交（`selected-dormant`）；原艙拆除之後重啟，照常走到 READY（`dead-root-selected`）。
- 留在當站（SOURCE）：門已改成一般開門、checkpoint 已落盤、紀錄還沒移除時 crash；重啟後參與者不在線、當站斷電，仍由正式的當站來源票載入當站、完成移除，門不再改、checkpoint 恰一次（`source-after-door`）。
- 前往新宇宙：物化之後（`after-materialize`；重啟後不重複物化）、投影 COMPLETE 之前（`before-complete`）重啟，都照原目的地續做；READY 時重啟，以及曾 READY、讀不到之後恢復，都以 RESTART_CLOSED 收尾、不重開通道（`ready-restart`、`ready-unreadable`）。
- 封存（spec D-33）：讀不到而封存、重啟之後當站紀錄錯配，參與者進艙時重試、回到準備、改封永久，給管理員的 ERROR 恰一則；原艙停用、斷電之後可以解除（`unreadable-invalid`）。
- 舊資料：M7 格式（RecordVersion 2）的未選定列，重啟後由開服接手轉 RETURNING、送回 exact B、列移除，期間不升級成 RecordVersion 3（`old-unselected`）。

還沒做完的：
- T14（正式端到端與 `explore-trip` 族）、T15（收尾）。T14 先做 Step 0，收 T13 審查的 M-3～M-7，以及 Step 0 `41446d7` 補審的 S0-M-1～S0-M-3（M8 SDD `t14/step0-from-t13.md` 與它的追加節；補審是 `t13/step0-review.md`，Approved with minor，C0／I0／M4，S0-M-4 不處理）。T12A 窄審只改 production Javadoc 的三項仍在 T15（M8 SDD `t15/from-t12a.md`）。
- V17 (d) 的跨 JVM 見證（M5 原生鏈 `w10`、`w11`）只在完整回歸跑：上一次是 `b10f596` 的 `run-all-b062fbe2…`（M8 build；M5 collapse 69 phase PASS，含 `w10`、`w11`；`src/main` 與 `1e18bc3` 相同）。T13 的 pin 沒有跑，T15 以最終 code pin 再跑一次（見下方「V17」）。
- 試玩版、main 合併、tag `m8`、人工代操作、工作樹退役：各自另問使用者（同 T12A 結案節）。

- 內容：`db92155..1e18bc3` 兩筆：`cbf8ab7`（`test(m8): 跨 JVM explore 族與舊資料`，10 檔）與 `1e18bc3`（`test(m8): explore 族負控的變數遮蔽`，只改 `m7-home-probe.ps1`）。10 檔是新增的 `M7ExplorePhases.java`（13 列的 phase 表、fixture、halt 與 final receipt、斷言），以及 `M7HomeProbe.java`、`M7ExploreDepartureGameTests.java`（V17 一案）、`M7HomeAttachActionTest.java`、`m7-home-probe.ps1`、`m7-inventory.json`、`run-all.ps1`、`.github/workflows/build.yml`、驗證 README 與 T4 檔 `M7HomeClosurePhases.java`（只在 `rows()` 加一行，依 plan Q1）。沒有加 mixin、相依或設定。
- Step 0 `41446d7`（`test(m8): T12A 窄審 Minor`，只改兩個 testmod 檔）在 T12A 結案文件 `db92155` 之前提交：編譯 `gate-m8-t13s0-compile-6ee0413e…`、M5 兩個 batch `gate-m8-t12a-t13s0-m5-e2eb6a1b…` 2／2、V23 `gate-m8-t12a-t13s0-v23-82805f73…` 1／1；mutation m27、m28、m29 都以原 marker 殺掉（M8 SDD `t13/step0-muts.out`）；`db92155` 的同 SHA CI（見下）含這一筆。Step 0 不在 T13 一席審查的範圍（`db92155..1e18bc3`），controller 另派一席補審（M8 SDD `t13/step0-review.md`）：Approved with minor，C0／I0／M4；清場在四次實跑都沒有遇到實體（`cleared=0`），補一個「真的有實體要清」的對照與清場前先 `Clearable.clear` 等三項交 T14 Step 0（`t14/step0-from-t13.md` 追加節），第四項（清場範圍是 production 判定的超集）不處理。
- 測試：原生 explore 族 13 列（`windows.native` 65 → 78 列、130 → 156 phase）；族負控 P_x 17（終局種類 4、列專屬 13）；GameTest 1 案（`M7ExploreDepartureGameTests.m7_rows_finish_with_original_meaning_under_m8`，放 `Entry`，該段 23 案；只在 Windows）；JUnit 1 案（`M7HomeAttachActionTest#generalSelectedRowAttachesTicketAndSpace`，`portable.junit` 182 → 183）。十段的 GameTest 合計 Windows 231、Ubuntu 54（不變）。
- 13 列與 plan：plan 原本是 11 列。第 12 列 `explore-unreadable-invalid` 依使用者 2026-12-09 09:16 的裁示加（見「T12A 結案（2026-12-09）」節的「使用者裁示」小節）。第 13 列 `explore-old-unselected` 是 V17 (c) 的原生替代：GameTest 兩種做法都不成立——正式出發之後以 checked restore 拿掉 Explore，journal 以 `REJECTED` 拒絕（`HomeSessionRecord.edge` 只允許 HOME 選擇邊拿掉 Explore；`gate-m8-t13-v17-r1-618b47cf…`）；以正式 journal 入口直接造的 M7 列沒有 runtime，當站斷電不轉 RETURNING（`LOW_NOT_RETURNING`；`gate-m8-t13-v17-r2-c5c94369…`）——依同一裁示的條件（controller 的讀法：做不出來就照 D5(ii) 加一列原生）改成原生列。原名 `explore-m7-unselected` 含數字，被 T4 檔的 nonce 樣式（列名部分是 `[a-z]+(-[a-z]+)+`）以 `M7_HOME_CONFIG_NONCE` 拒絕而改名（原 root `m7-home-0167ad52bd28-explore-m7-unselected` 保留）。做法是正式出發 → 正式取消收尾 → 沿用正式出發的租約，以正式 journal 入口造 M7 格式的未選定 SUPERPOSITION → halt；捷徑只在 crash 端，reopen 走真正的開服接手。
- V17：GameTest 承接 (a) 已選 HOME → M7 續行、(b) CLOSE 待收尾 → M7 收尾；(c) 是第 13 列；(d) 舊候選列**沒有試做** 30 分鐘的 GameTest，直接交 V20 的既有案：M5 GameTest `M5CollapseGameTests#dormant_source_receipt_resumes_only_on_a_powered_enabled_entry_edge`、`#native_source_selection_collapses_returns_the_cohort_and_opens_the_door_windows`、`#nether_side_doors_are_refused_and_an_m4_source_receipt_still_completes_windows`（同 SHA CI 的 M5 GameTest 必跑），以及 M5 跨 JVM 鏈 `w10`、`w11`（只在完整回歸：上一次是 `b10f596` 的 `run-all-b062fbe2…`，M8 build，PASS；下一次是 T15）。M8 的 `HomePassage`、`HomeClosure` 不碰舊候選列由型別保證，沒有明確斷言。使用者 2026-12-09 09:16 回覆「其他兩件照你的建議」，controller 讀成的建議是「做不出來就交給 V20」；這裡不是做不出來，是沒有試做。controller 接受這個偏離（T13 審查 M-1），已告知使用者（2026-12-09 16:0x，controller 在對話中告知）。controller 接受的理由：這些案每次完整回歸都在 M8 build 上跑、驗同一個 M5 原意，補試做要新 pin 並重跑 Entry 段與 S14（約 1.5 小時）；審查判斷覆蓋大致足夠，列 Minor。型別保證的依據：`HomePassage.tick` 只收 `HomeSessionRecord`，唯一的呼叫點是 `CollapseService.java:280`；`HomeClosure` 在 `:135-136`、`:152-153` 先以 `instanceof HomeSessionRecord` 過濾（行號是 `1e18bc3` 的）。
- 與 plan 字面的其他偏離（controller 的決定，不是使用者裁示）：
  - `explore-source-after-door`（第 6 列）採主案：cut 在 checkpoint 之後、移除之前，比列名的「改門之後」再晚一步（磁碟上門已是一般開門、checkpoint 已落盤、紀錄還在）。做法是在 checkpoint 的窗口武裝 `M7NativeSaveFault`（只讀使用），讓移除的 checked 寫出失敗之後 halt；第一次就 PASS，沒有用到備案（cut 在改門之後、checkpoint 之前；草稿審查 SPEC-02 指出備案在磁碟上看不出改門，沒有辨識力）。「checkpoint 本身沒有撞到故障」缺見證；磁碟終局相同，不影響列的結論，審查 M-5 交 T14 的 Step 0。
  - 單列 `-Only` 有幾列合併在同一次跑（plan 寫每列一步）；都在 `db92155` 加未提交的改動上跑，只當開發證據，乾淨 pin 的證據是 S12、S14。
  - S16 的 mutation 位置：plan 寫 CPM :868（`efef17c` 的行號），`1e18bc3` 是 :936。
  - 負控數依實測：plan 補充的備稿估 744／834／127 是 12 列時的；13 列是單份完整 753、`-Family explore` 分片 136（實測）、門態九份彙總 843（CI run 48256328000 實測）、family 七份 823（推算，未驗：CI 只跑門態組合，本機 run-all 不產生分片）。
- 定向驗證（S12～S15 在 `cbf8ab7` 或 `1e18bc3` 的乾淨工作樹上跑；S16 的 mutation 不提交、跑完還原；summary 與 root 在 `.superpowers/verification/`，log 在 M8 SDD `t13/impl/logs/`）：
  - S12 `-Family explore` 兩輪：第一輪 `cbf8ab7`（`m7-home-run-b75e5ae2cd8d`，472.1 秒）13 列 PASS，`-SelfTest` 失敗（見下方「保留原判的 FAIL」），以 `1e18bc3` 的 runner 重驗同一份 summary：`M7_HOME_VERIFIED_SHARD PASS rows=13／78 phases=26 negativeChecks=136`；第二輪 `1e18bc3`（`m7-home-run-a10f3905af09`，454.5 秒）：`M7_HOME_VERIFIED_SHARD PASS rows=13／78 phases=26 negativeChecks=136 selfTestSeconds=1.1 selection=family:explore HEAD=1e18bc3…`。
  - S13（`cbf8ab7`）：`Entry` 段 `M7_VERIFIED PASS platform=Windows segment=Entry junit=0 gametest=23`（`m8-t13-entry-cbf8ab75`）、`Main` 段 `junit=183 gametest=36`（`m8-t13-main-cbf8ab75`），兩段的 `-VerifyOnly -SelfTest` 都 PASS；`M7HomeAttachActionTest` 6／6（`gate-m8-t13-s13-M7HomeAttachActionTest-4d72c06c…`）。`1e18bc3` 只改 runner 的 SelfTest，不經過這兩段與 JUnit，沒有重跑（審查確認這個推論）。
  - S14 全部 78 列（`1e18bc3`，`m7-home-run-80e7dbd61f21`，2886.9 秒，約 48 分，沒有跨午夜）：`M7_HOME_VERIFIED_COMPLETE PASS rows=78 phases=156 negativeChecks=753 selfTestSeconds=9.8 selection=all HEAD=1e18bc3…`。explore 13 列合計 457.7 秒（每列 33.3～37.0 秒），corridor 族 10 列 380.4 秒。
  - S15：在同一個 pwsh 收 `-VerifySummary … -ExpectedHead 1e18bc3 -RequireComplete` 的輸出，套 `run-all.ps1` :62、:313 的 regex，各恰一行（`S15 ExpectedHead hits=1`、`S15 startHead hits=1`）。
  - S16：CPM 的 `if (!row.selected())` 改成 `if (!row.homeSelected())`，`generalSelectedRowAttachesTicketAndSpace` 以 `ATTACH_GENERAL_SELECTED_DROPPED` 失敗、其餘 5 案通過（`gate-m8-t13-s16-mut-M7HomeAttachActionTest-0a6d4429…`）；還原後 SHA-256 與 mutation 前相同（實作報告；審查沒有另外核對）。
- 保留原判的 FAIL（原 root 與原判都不改；修正之後以新 nonce 重跑）：
  - `m7-home-b9c0c3bd39b8-explore-select-moved`（reopen）：`UUID string too large`；crash 的 setup 寫了 `UniverseId.toString()`，改寫 `universe.value()`。
  - `m7-home-db85af8ae681-explore-home-select-pending`（crash）：點門之後、HOME 選擇邊寫出之前，候選照常 checked 追加，和點門時記下的列逐字比對不成立；改核「未選定的 SUPERPOSITION、RecordVersion 3、flushed＝current、沒有隔離」。這次的斷言訊息印了整列，log 長到 32 MB；之後的斷言訊息都改印列的摘要。
  - `m7-home-0167ad52bd28-explore-m7-unselected`（crash 啟動）：`M7_HOME_CONFIG_NONCE`，列名含數字，改名。
  - S12 第一輪的 SelfTest：`M7_HOME_SELFTEST_MISSED：explore-select-moved-0`（M8 SDD `t13/impl/logs/s12-family-r1-verify.log`）。列專屬負控的變數 `$case` 在 `Test-M7Rejected` 的 scriptblock 裡被參數 `$Case` 遮住（PowerShell 變數不分大小寫、動態範圍），override 沒有套上；`1e18bc3` 改名並先算好 override。合成 receipt 檢查直接呼叫斷言函式、不經過這個 scriptblock，所以沒有抓到。
  - 另外保留：V17 (c) 的兩次 GameTest（判斷可行性的 onlyBatches 定向 run，見上）；S15 第一次以 log 檔套 regex 得 hits=0（`s14-full-r1-s15.log`），是 console code page 把全形「（」寫壞，不是 runner 的問題。
- 審查：一席（規格＋品質）Approved with minor，C0／I0／M8（M8 SDD `t13/review.md`）。綁定界線（`src/main` 0 行、T4 檔只在 `rows()` 加一行、沒有新 mixin、沒有放寬既有斷言或時限）都守住；13 列的 crash／reopen 斷言大多有辨識力（錯誤行為會落到別的終局或具名見證失敗）；常數在 run-all、build.yml、inventory、驗證 README、runner 之間一致，負控數與實測相符；修正前的 FAIL 原 root 都保留。
- Minor 的去處：不另開 T13 修正輪，因為都是 Minor、T13 pin 已有定向證據；這些是 controller 的決定，不是使用者裁示。M-1（V17 (d) 的結案措辭）與 M-2（驗證 README 三處沒跟上 explore 族）在 T13 結案文件處理，M-1 提到的 V17 GameTest Javadoc 的引用併在 T14 Step 0 的 M-3 一起改；M-3～M-7 移到 T14 的 Step 0（M8 SDD `t14/step0-from-t13.md`）；M-8（testmod 的大段重複）記入 M8 note 的技術債表。M-3～M-7 分別是規劃期的句子與「待補」字樣、失敗訊息可能放大 log 而部分錯因缺細節、第 6 列主案缺「checkpoint 本身沒有撞到故障」的見證、第 13 列的 `convertedToReturning` 看記憶體而且沒有綁在開服接手、第 3 列的 `rootUntouched` 依賴「提交當 tick 就停服」。
- 同 SHA CI：run 48256328000（`1e18bc3`，push）attempt 1，12 個 job 全 success；aggregate `M7_HOME_AGGREGATE_COMPLETE PASS combination=doorState summaries=9 rows=78 phases=156 negativeChecks=843`；corridor 片兩份分片 `rows=10／78 negativeChecks=127`（corridor）、`rows=13／78 negativeChecks=136`（explore）；corridor 原生分片的執行 step 2508 秒（約 42 分，低於約 50 分的回報線與 60 分上限）；M7 Main 405、Corridor 361、Select 348、Passage 311、HomeDoor 371、Entry 374、EntryTrip 286、ExploreSelect 418、ExploreDoor 302、ExploreTrip 306、Scale 219 秒（都低於 450 秒回報線）；`m7-validation` Windows 約 67 分；windows-native 原生 1116 秒。
- CI 的 corridor 原生分片：T13 起是 corridor 10 列＋explore 13 列；實作報告以本機秒數外推執行 step 約 30 分（快的 runner）～46 分（慢的 runner），審查改用 CI 那一期的本機 corridor 秒數當分母，慢的約 47 分；`1e18bc3` 的 CI 實測約 42 分（2508 秒）。執行 step 上限 60 分，超過約 50 分先報使用者。
- 上一筆文件的同 SHA CI：`db92155`（T12、T12A 結案文件，含 T13 的 Step 0 `41446d7`）的 run 48242219918（push）attempt 1，12 個 job 全 success；windows-native 的原生 1080 秒、M5 416 秒；M7 Main 266、Corridor 202、Select 203、Passage 207、HomeDoor 223、Entry 189、EntryTrip 156、ExploreSelect 228、ExploreDoor 184、ExploreTrip 174、Scale 145 秒；corridor 原生分片的執行 step 1208 秒（約 20 分）。
- 額度：本機的定向驗證沒有遇到 AccessDenied、變慢逾時或 M5 熔岩；CI 單一 job 重跑：run 48256328000 是 attempt 1 全 success，沒有使用。T13 沒有完整回歸。
- 預期值（T13 之後；T14 會再改，T15 的完整回歸以實測為準）：`windows.native` 78 列、156 phase（`m7native=COMPLETE:78`）；原生負控單份完整 753、門態九份彙總 843、family 七份 823、`-Family explore` 分片 136、corridor 分片 127（不變）；`portable.junit` 183、`windows.gametest` 178；`-M7Game` 只有 `Entry` 由 22 變 23（`Main:36,Corridor:36,Select:28,Passage:24,HomeDoor:23,Entry:23,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10`）；完整回歸的 JUnit 1338（T12A 的 1337＋1，推算，T15 實測）。驗證 README 的 `m8-accept-check` 範例行已是這組值（`-JUnit` 仍寫 `<JUnit 總數>`）。
- plan：Task 13 的 8 個核取框依具名證據全勾；列的清單補上第 13 列；結案說明寫在 Task 13 的「結案」；變更紀錄另加「T13 結案時的調整」。Task 13～15 寫成條件式的常數照「V17 (c) 改原生列時」那一組（T14 之後 86／172，T15 `-Rows 86 -Phases 172`），原句不改。
- 驗證 README（`scripts/verification/README.md`）本筆改四處：審查 M-2 的三處（`-VerifyAggregate` 的範例改成 9 份與 7 份、summary 的 family 清單、合法組合，都補上 entry 與 explore），以及 V17 那一段寫明 (d) 沒有試做（審查 M-1）。
- 本節文件審查：一席審查「修正後可提交」，C0／I3／M7（M8 SDD `docs-t13/review.md`），第二版改完；同一席窄審 10 項都關閉，另提 Minor 1（可選，不處理）。

## T12A 結案（2026-12-09）

狀態：T12A（投影艙第一次出現的粒子與佔位致死）以 code pin `b10f596e661ce91ea9d81e2fbcfec8c359d63022` 結案。T12（留在當站）以 code pin `379d976bcca20a0ddc63d4ab4dca4ee148f13939` 一起結案：它的完整回歸偶發失敗，使用者 2026-12-09 09:16 選 (b)（併入 T12A 的完整回歸）；controller 以含 T12 程式的 `bb4634a`、`b10f596` 的完整回歸代替（見下方「T12：留在當站」與「使用者裁示」）。

玩家看到的改變（T12 的見下方小節）：
- 投影艙第一次在某個宇宙出現的那一刻（從原艙出發與從投影艙出發都一樣）：
  - 7×7×7 範圍內的玩家都死亡，不分模式（含創造與旁觀）；不死圖騰與抗性擋不住，跨世界傳送還沒確認的也一樣。死亡訊息是「%1$s 被憑空出現的投影艙壓死了」（GameTest 驗死亡封包的 key，以及死後沒有送出會換掉死亡畫面的關閉畫面封包；死亡畫面本身要人工試玩看）。只貼著外殼外側的人不受影響（GameTest）。
  - 死者的物品照原版掉落：旁觀者背包裡的不掉，游標上與合成格裡的會掉，另開著容器畫面時也一樣。掉落物、經驗球與肩上的鸚鵡都移進艙內、停住；門開著，可以進去撿（GameTest）。
  - 範圍內原有的非玩家實體一律消失、不掉落（GameTest：豬、地上的煤炭、船、箱子礦車與裡面的鐵錠、跨邊界的盔甲座、正在死亡的大史萊姆與分裂體）。
  - 艙體六面外側冒出藍白色粒子（dust transition 與 `END_ROD`），附近的玩家看得到；沒有音效，留給以後（GameTest 只驗收到兩種粒子）。
  - 有人死、或有實體被移除時，伺服器記一則 INFO，帶 session、艙、目的地、選門者、死者與移除數（GameTest、M5 GameTest）。
- 出現之前先等目的地的實體從存檔讀回，之後才寫方塊，所以不會有實體事後出現在外殼裡（GameTest）。
- 只有第一次出現會致死。已出現過、存檔失敗要重寫，以及再次造訪要補外殼時，照舊等人離開，不致死；旁觀者照舊不擋（M5 GameTest）。
- 死者的 playerdata 在那次存檔之後立即存下：之後當機，死者不會帶著物品活在外殼裡（M5 GameTest 與 GameTest；專用伺服器。單人或區網的主機玩家見「T12A 待使用者知悉（controller）」節第 9 點）。

還沒做完的：
- T13 的 Step 0（T12A 窄審只改 testmod 的三項，M8 SDD `t13/step0-from-t12a.md`）已提交為 `41446d7`；接著是跨 JVM 的 explore 族與舊資料（T13，依使用者 2026-12-09 的裁示是 12 列）、正式端到端（T14）、收尾（T15）。窄審只改 production Javadoc 的三項延到 T15，在最終 code pin 之前做（M8 SDD `t15/from-t12a.md`）。
- 試玩版：plan [P-6] 只限制 T12A 結案之前不作；之後要不要作，與 main 合併、tag `m8`、人工代操作、工作樹退役一樣，各自另問使用者。

- 內容：`379d976..b10f596` 六筆：Step 0 `81f887b`（`docs(m8)`，T12 審查的 Minor，只改註解、Javadoc 與驗證 README）、RED `62ff25e`、feat `1e93b72`、只改測試的 `bb4634a`、審查修正的 RED `1eb75a9` 與 `b10f596`。production 新增 `ProjectionArrival.java`，修改 `DestinationPreparer.java`、`ProjectionWriter.java` 與兩份 lang；`HomePassage.java` 只在 Step 0 改註解。沒有改 T4 檔，沒有加 mixin、相依、存檔欄位、damage_type 或設定。
- 測試：GameTest V23 1 案（`first_arrival_kills_everyone_inside_and_keeps_their_items`，放 `ExploreTrip`，該段 10 案）；M5 改寫 4 案，另在 `prepare_new_runs_the_destination_side_then_opens_the_passage` 加一個 witness（M5 的案名、batch、tickLimit 都不變，仍是 60 案）；JUnit 2（`M7ExploreArrivalTest`）。十段合計 Windows 230、Ubuntu 54。
- RED：每一步的失敗都和備稿預測相同，只有一處例外：unconfirmed 案在舊行為下預測逾時，實際在收斂當下以 `aliveWhileWaiting=false` 失敗；這個 witness 一併核保留確實擋在寫入之前，而舊行為在寫入器裡就被玩家擋住、保留沒有生效。仍是舊行為造成的失敗，斷言沒有改。審查修正的 RED 是 V23 的 `NOT_KILLED`：三名死者都收到關閉畫面的封包。
- mutation：30 項全部以指定原因殺掉：第一輪 24 項中，23 項在 `1e93b72` 殺掉（SDD `t12a/impl/muts.out`）；m04 在補測試的 `bb4634a` 上重跑殺掉（`t12a/impl/muts-m04-rerun.out`，`gate-m8-t12a-mut-m04-m5-3-8f199d54…`、`…-m5-4-b77c19c9…`）。fix1 改寫的 m02、m03、m14、m15 與新增的 m25～m30 共 10 項在 `b10f596` 殺掉（`t12a/impl/muts-f1.out`），其餘 20 項沿用第一輪的結果。m04 第一次失敗在別的地方，原 root 保留。已知沒有殺手 7 項，只靠程式審查（plan Task 12A 表中的 5 項，加審查修正的 2 項）。
- focused：`bb4634a` 一次：JUnit 6 類、`ExploreTrip` 10、`ExploreDoor` 15、`EntryTrip` 14（各段再以 `-VerifyOnly -SelfTest` 驗過）、M5 GameTest 60、`m5-collapse-probe` 的 w4、w4b、w6、w6x；`b10f596` 一次：同樣的 JUnit 與三段、M5 GameTest 60，依 fix1 的指示沒有重跑 collapse probe。都 PASS。fix1 之後（上限 150），RED、GREEN、m02 的寫入失敗殺手與 `b10f596` 的 focused 四次實測，寫入失敗案退避之後回到準備的等待都是 2／150 tick。
- 審查：正式三席 規格 Approved with minor（Minor 4）、品質 production Changes required（Important 1、Minor 4）、品質測試 Approved with minor（Minor 7）。Important 是死後收畫面送出的關閉畫面封包會把 client 帶死亡訊息的死亡畫面換掉（`PRODUCTION-01`，反駁驗證後成立）；審查修正（fix1）改用不送封包的 `onHandledScreenClosed()`，Minor 也在同一輪處理。fix1 窄審三席（closure、production、測試）都是 Approved with minor，沒有 Critical 與 Important；Minor 5＋2＋2（`F1-TESTS-02`＝closure `F2`）。都不在 T12A 改程式，因為改 production（即使只有 Javadoc）會讓 `b10f596` 的完整回歸作廢。去處：只改 testmod 的三項（`F1-TESTS-01`、`F1-TESTS-02`＝closure `F2`、closure `F5` 的 M5 部分）移到 T13 的 Step 0（M8 SDD `t13/step0-from-t12a.md`），T13 照 plan 的門檻（一席審查＋定向＋同 SHA CI），不碰 `src/main`；只改 production Javadoc 的三項（closure `F1`、`PRODUCTION-F1-01` 的 Javadoc、`PRODUCTION-F1-02`＝closure `F5` 的 `ProjectionWriter` 部分）延到 T15，在最終 code pin 之前做，由 T15 的完整回歸與整分支兩席審查涵蓋（M8 SDD `t15/from-t12a.md`）；只在 SDD 的 closure `F3`、`F4` 與 `t12a/design.md` 的順序句（closure `F1` 的 SDD 部分）已在 T12A 內改好；`PRODUCTION-F1-01` 的行為面（寫入失敗、Controller 沒有寫成時，已寫的格可能在人身上）不改程式，列 M8 note 的已知限制表。這些是 controller 的決定。各項處置見 plan Task 12A 的「結案」。
- 與 plan 字面的偏離（controller 的決定或核可，不是使用者裁示）：plan Task 12A「`ProjectionArrival` 的內容」第 4 步（`b10f596` 的 :857）寫死後 `closeHandledScreen()`，實作改用 `onHandledScreenClosed()`；預期值以實際為準（`portable.junit` 180 → 182、JUnit 1335 → 1337，plan 接 T12 草稿寫 179 → 181、1334 → 1336）；mutation 由 24 項增為 30 項、已知沒有殺手由 5 項增為 7 項，m15、m21、m23 以等價的單處取代表示；focused 的 JUnit 多兩類，`b10f596` 那次沒有重跑 collapse probe；測試多了幾項前提自核與 witness（plan Task 12A 的「結案」列出）。
- 完整回歸：`run-all-b062fbe2d4474c67ae23380dc45a1bfa`（`b10f596`，2026-12-09 06:50:03～10:39:04，3 時 49 分，沒有跨午夜）自然 `END ALL exit=0 HEAD=b10f596…`、`OUTER_EXIT=0`；`summary.json` SHA-256 `82A4F2CA8C0865055B45160014DD0D874A0A1CA0916FE9949D526BE5E8AA9ED0`；`m7native=COMPLETE:65`、`m7game=Main:36,Corridor:36,Select:28,Passage:24,HomeDoor:23,Entry:22,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10`（和 T11 那次比，`Passage` 由 18 增為 24、`ExploreTrip` 由 9 增為 10，其他段不變）、`m7scale=PASS:15`、`m6=35/35`、`junit=1337`。`m8-accept-check` 正例 `ACCEPT_FAILS=0`（`-JUnit 1337`、`ExploreTrip:10`，`-ExpectedHead b10f596…`），舊值負控 `ACCEPT_FAILS=4`、exit 1。比 `bb4634a` 那次慢 83 分，主要是 `m7-home-native` 108 分（上一輪約 42 分），全部通過、沒有逾時。
- 先前的 pin `bb4634a` 的完整回歸：`run-all-98284c41a1a04db48669ace3d71c6324`（`bb4634a`，2026-12-09 03:46:55～06:12:59，2 時 26 分，沒有跨午夜）自然 `END ALL exit=0`、`OUTER_EXIT=0`；`summary.json` SHA-256 `DDE674AF5631C2C96BEC4A588F8524B640E74EC3D3C0E94368832D0331DC0A25`；`m8-accept-check` 正例 `ACCEPT_FAILS=0`（`-JUnit 1337`、`Passage:24`、`EntryTrip:14`、`ExploreTrip:10`，`-ExpectedHead bb4634a…`），舊值負控 `ACCEPT_FAILS=4`、exit 1；本機額度都沒有動用。它含 T12 的程式（`379d976` 之後），是 T12 的完整回歸依使用者裁示 (b) 併入時採計的兩次之一；`bb4634a` 已被 `b10f596` 取代，不採計為 T12A 結案。
- 同 SHA CI：run 48192038626（`b10f596`，push）attempt 1，12 個 job 全 success；windows-native 的原生 1104 秒；M7 Main 381、Corridor 345、Select 369、Passage 287、HomeDoor 357、Entry 331、EntryTrip 269、ExploreSelect 430、ExploreDoor 300、ExploreTrip 315、Scale 195 秒（都低於 450 秒回報線，`ExploreSelect` 最接近）；`m7-validation` Windows 約 65 分；corridor 原生分片約 21 分。
- `bb4634a` 的 CI：run 48146091922（push）attempt 1，12 個 job 全 success；`ExploreTrip` 333 秒（當次機器偏慢，低於 450 秒回報線）、`Passage` 302 秒。
- 額度：`bb4634a` 的 AccessDenied、變慢逾時、M5 熔岩與 CI 單一 job 重跑都沒有動用；`b10f596` 的 AccessDenied（2 次）、變慢逾時（1 次）、M5 熔岩（1 次）與 CI 單一 job 重跑（1 次）都沒有動用。
- plan：Task 12A 的 6 個核取框依證據勾；「`ProjectionArrival` 的內容」第 4 步的 `closeHandledScreen()` 原句保留，句末標註已核可的偏離。Task 12 的 6 個核取框全勾（S5 依使用者裁示 (b)），見下方小節。Task 13～15 的列數與常數依使用者 2026-12-09 的裁示改（見下方「使用者裁示」），變更紀錄另加一點。
- 驗證 README（`scripts/verification/README.md`）本筆補一處：`holdEntityStorage` 那一條加上審查修正後的 600 ticks 案。T12A 的段數、案數與完整回歸預期值已在 `1e93b72` 寫入。
- 本節文件審查：第一版兩席審查（證據、一致性）都是「修正後可提交」：Important 2（`EVID-I1`、`EVID-I2`＝`CON-01`）經反駁驗證成立、Minor 26（M8 SDD `docs-t12a/review-workflow.json`），第二、三版改完；第四版（補數字、T12 併入、使用者 2026-12-09 的裁示）一席審查「修正後可提交」，Important 4、Minor 8（M8 SDD `docs-t12a/review-v4.md`），第五版改完；同一席窄審第四版各項都關閉，另提出 Important 1（Step 0 已提交、入口仍寫成下一步）與 Minor 1，controller 改完，同一席確認關閉。

### T12：留在當站（結案；完整回歸依使用者裁示併入 T12A）

- 玩家看到的改變：選了「留在這裡」的門，全員回到當站之後，原參與者在當站艙內、當站有電，就收尾：當站的門改成一般開門、存檔、這一趟的紀錄移除，整座艙解除忙碌；參與者看到「量子態塌縮。」，提交塌縮時與收尾時各一次（spec 修訂 E-6）。收尾的紀錄寫不出去時退避重做（200 tick 起，上限 12000 tick）；嘗試過改門之後，重做不再要求有人、有電。當站紀錄錯配或損壞時永久封存（門關上，門口有東西時開著；「量子通道無法開啟，已封存。」；一則給管理員的 ERROR）；讀不到時封存，重啟之後重試一次；只是有寫入還沒確認、一時判斷不了時只等（GameTest 6 案、JUnit 3 案）。
- 內容：`030bca1..379d976` 三筆：Step 0 `c459da3`（T11 審查的 Minor；其中 `PRODUCTION-02` 改行為：到期時若有被拒而待重試的永久原因，就沿用、不重判；到期後第一次寫入不等退避，之後依退避，退避期內不重寫、不放棄）、RED `35b6a84`、feat `379d976`。production 改 `HomePassage`、`SessionRecoveryState`（新的 SOURCE 移除入口 `finishHomeSource`）；`CorridorPageManager`、`SuperpositionSessionManager` 只改 log 字句與註解。沒有改 T4 檔。
- 測試：GameTest 6 案（`M7ExploreSourceGameTests`，放 `Passage`，該段 24 案）；JUnit 3 案（`M7ExploreSourceFinishTest`），另有 Step 0 的 1 案。mutation 40 個、44 次全部以指定原因殺掉；focused 在 `379d976` 全 PASS（JUnit 10 類，`Passage` 24、`EntryTrip` 14、`ExploreTrip` 9、`ExploreDoor` 15、`HomeDoor` 23，M5 GameTest 60）。
- 審查：正式三席（規格、品質 production、品質測試）都是 Approved with minor（Minor 1＋2＋3），沒有 Critical 與 Important。Minor 由 T12A 的 Step 0 `81f887b` 收掉；其中兩項的文件部分寫在這裡（`SPEC-01`＝`TESTS-01` 的 Javadoc 已在 `81f887b` 改；`TESTS-02` 不改程式）：
  - 規格席 `SPEC-01`＝測試席 `TESTS-01`：重做時等當站恢復超過 600 tick 的那則 WARN 沒有 GameTest 殺手。`TechnicalWait` 的 600 tick 門檻與同一段只記一次由 `M7HomePassageDecisionTest` 驗；SOURCE 重做分支在等待時發出 WARN，以及 WARN 的字句，都只讀碼。列 T15 的讀碼清單（見已知限制表）。
  - 測試席 `TESTS-02`：plan 的具名 RED `source_technical_wait_neither_seals_nor_closes` 在只套測試時就通過：它守的分支是和收尾案一起加入的，從 git 歷史重現不出它的 RED。鑑別力由 mutation a11～a14 證明，controller 接受以 mutation 代替這一案的 RED。
- 同 SHA CI：run 48111645225（`379d976`，push）attempt 1，12 個 job 全 success；Windows 原生建置與 GameTest（含 default GameTest，本機失敗的經驗球案在內）1084 秒；M7 Main 305、Corridor 263、Select 253、Passage 239、HomeDoor 264、Entry 258、EntryTrip 201、ExploreSelect 280、ExploreDoor 256、ExploreTrip 199 秒。
- 完整回歸：`run-all-ebeec401365e4fefac4ce1f7c1e6b20d`（`379d976`，2026-12-09 00:53:59 啟動，01:06 停在 full）FAIL，原判保留：default GameTest 166 案 1 失敗，M2 既有案 `m2corridorgametests.native_experience_orb_crosses_seam_and_returns_before_cleanup_windows`（`orbPageTriggeredRemap=false`；log `M2_ORB_WALL_TIMEOUT elapsedMs=30001 testTick=2382`）。controller 依 log 判斷 tick 速度不慢，是第二頁一直沒有建完；不符變慢逾時重跑規則的條件（log 證明伺服器明顯變慢），所以沒有重跑。同一 pin 以 onlyBatches 單跑兩次都通過（14、11 秒，`gate-diag-t12-orb-1-7b3408f7…`、`gate-diag-t12-orb-2-cdbd221a…`；這是診斷，不是回歸重跑）；同案在 T10、T11 的回歸各 13、8 秒通過，`379d976` 的 CI 也通過。推論是整套一起跑時偶發，不是確定性的破壞；原因沒有查明。之後含 T12 程式的 `bb4634a` 完整回歸通過（經驗球案 03:54 通過），`b10f596` 見上。
- 額度：`379d976` 的 AccessDenied、M5 熔岩與 CI 單一 job 重跑都沒有動用；變慢逾時重跑因條件不符沒有使用（見上）。
- 使用者裁示（2026-12-09 09:16）：題目是下方「使用者裁示」小節第 1 點，使用者選 (b)。`379d976` 的原判保留；T12 以 `379d976` 結案，完整回歸以含 T12 程式的 `bb4634a`（`run-all-98284c41…`）與 `b10f596`（`run-all-b062fbe2…`）的 PASS 代替，比照 T2 併入 T3、T4 的前例（controller 的讀法）。plan Task 12 的 S5 勾起來。

### 使用者裁示（2026-12-09 09:16）與告知

使用者 2026-12-09 00:05：「繼續，進入無人職守可以接下去做」。controller 的讀法：依既有規則連續做 T12 → T12A → T13 → T14 → T15，不等回覆；需要使用者裁示的事記下來、跳過那條路，其他能做的照做。

無人值守期間累積、交使用者的三件事（題目由 controller 整理）：
1. T12 完整回歸的處置：(a) 以 `379d976` 換新 root 重跑一次；(b) 併入 T12A 的完整回歸（比照 T2 併入 T3、T4 的前例）；(c) 先深入調查。controller 建議 (b)：含 T12 程式的 `bb4634a` 完整回歸已 PASS（`b10f596` 的完整回歸當時進行中，之後 10:39 PASS）。
2. T13 是否加 D-33 的真重啟列（`explore-unreadable-invalid`）。加列要改 plan 中 T13～T15 的驗收常數，以及使用者在 Q1、Q3 看過的 19 列。controller 建議只加這一列（T11 建議的兩列都加不建議）。
3. V17 (c)(d) 做不出來時的處置。controller 建議 (c) 先以 30 分鐘為限試做 GameTest，做不出來就加一列原生；(d) 交給 V20 的 M4～M6 既有案。

使用者 2026-12-09 09:16 原話：「T12 選 (b)，其他兩件照你的建議」

T12 選 (b)（併入 T12A 的完整回歸）是使用者的選擇。以下是 controller 的讀法（使用者可更正）：第 1 點是 (b) 的做法，第 2、3 點是「其他兩件照你的建議」的內容。
- T12 選 (b) 的做法：以 `bb4634a`、`b10f596` 兩次 PASS 代替 T12 的完整回歸，`379d976` 那次 FAIL 的 root 與原判保留；T12 與 T12A 一起結案。
- T13 加 `explore-unreadable-invalid`（只加這一列）：plan Task 13～15 的常數改成原生 77 列、154 phase，aggregate `summaries=9 rows=77 phases=154`；T14 之後 85／170；T15 `-Rows 85 -Phases 170`；使用者看過的「19 列」變成 20 列。負控數依 T13 實測（備稿估：單份完整 744、門態彙總 834、explore 分片 127）。
- V17：(c) 先以 30 分鐘為限試做 GameTest；做不出來就照 D5(ii) 加一列原生「RecordVersion 2 未選定列重啟回 B」，常數再 +1（78／156，T14 之後 86／172，T15 `-Rows 86`）。(d) 做不出來就交給 V20 的 M4～M6 既有案。plan 寫成條件式（Task 13 的「補充（2026-12-09，使用者裁示）」）。

已告知（2026-12-09 10:5x，controller 在對話中告知）：CI 的 corridor 原生分片（執行 step 上限 60 分）在 12 列時最壞約 49／54 分（慢的 runner／極端），13 列時約 51／56 分（T13 備稿第 2 節；原告知 43～45 分）；實測超過約 50 分時先報。

已告知（2026-12-09 14:1x，controller 在對話中告知）：「T12A 待使用者知悉（controller）」節的 9 點，以及 T12A 新增的三項已知限制（見已知限制表），以白話摘要。

與 M8 程式無關的環境處置：
- Remember 外掛：2026-12-09 13:29 本機 CPU 約 70%，是 Remember 外掛的 hook 卡住空轉；使用者選「現在清掉＋測試期間停用（建議）」，`~/.claude/settings.json` 的 `remember@claude-plugins-official` 為 `false`，13:37 之後 CPU 約 5～10%。**M8 本機測試結束後要提醒使用者恢復這個外掛。** `b10f596` 完整回歸的 `m7-home-native` 變慢，controller 推測可能與此有關，沒有 CPU 紀錄可證實。
- 藍畫面：Windows 錯誤報告把 2026-12-09 13:42 的藍畫面（0x3B）歸到 `WiseTDIFw64.sys`（2026-12-08 解除安裝之後沒有重新開機）。13:43 重新開機之後，它的服務登錄已不存在；`C:\Windows\WiseTDIFw64.sys` 與 `WiseHDInfo` 驅動（Manual、Stopped）仍在，由使用者自行處理。使用者原話「繼續剛剛電腦又關閉，應該不會被WISE影響了」。

## T11 結案（2026-12-08）

狀態：T11（一般門旅程的封存、同艙一次一趟、旅程中的原艙拆除）以 code pin `71e6075c2752218cf7be61c6ea10cb6d277609bc` 結案。T11 之前另有一筆只改測試的修正 `12ec798`。

玩家看到的改變（只有經一般門前往另一個宇宙的旅程；選 HOME 的回程照 M7，不變）：
- 旅程遇到目的端失敗、當站紀錄持續失效，或傳送失敗又無法回滾時，改成封存（T10 是退避重試或一直等待）。當站的門關上（門口有東西時開著；之後任何人都可以照一般方式開關），在線的參與者看到「量子通道無法開啟，已封存。」。封存期間整座艙（原艙與各投影艙）都忙碌，不能出發。
- 封存之後怎麼走，依原因分三類：
  - 寫入一時失敗（目的宇宙的配置紀錄或投影沒有寫成）：原參與者從艙外走進當站艙內、當站有電、等待期已過，就重試，前往同一個宇宙。連續失敗時等待加倍（200 tick 起，上限 12000 tick），確認目的地成功之後重算（GameTest）。
  - 目的宇宙建不起來，或當站紀錄讀不到：封存的那一次開服期間不重試，之後每次開服最多重試一次。開過通道的不重開，要等下次開服、當站讀得到時才結束。開服之後原參與者在當站艙內時，若當站紀錄已錯配或損壞，旅程會回到準備、再改封成永久原因，原艙才有解除的路（當站讀不到的路徑：GameTest，以同一個 JVM 的開服集合模擬；目的宇宙建不起來：只有 JUnit 的重試分類；跨 JVM 的列見「還沒做完的」）。
  - 永久原因（目的地已有別座艙的投影、選中的已知宇宙已不能去、當站紀錄錯配或損壞、傳送失敗又無法回滾）：不重試，伺服器記一則給管理員的 ERROR，帶解除方法。傳送無法回滾時不重送、不拉回那位玩家。管理員停用原艙、原艙沒電之後可以拆掉原艙；這一趟的紀錄留著，當站與同艙其他投影艙仍然不能出發（M7 的解除路徑，GameTest）。
- 當站自己的紀錄錯配、損壞或讀不到時封存；只是有寫入還沒確認、或一時判斷不了時只等，不封存（GameTest、JUnit）。還在等原參與者進艙時不檢查，有人進艙、開始準備之後才檢查（GameTest）。通道開著時，只要還沒全員跨越、當站有電且結構完整，就每 tick 檢查。
- 通道剛好到期的那一刻，若當站有電、結構完整，而紀錄已永久失效，就先封存，原艙才有解除的路。全員都已跨越、還沒收尾時也一樣，已經跨越的人也會看到「已封存」（controller 決定保留，見已知限制表）。不改的話，通道會以到期關閉，進入收尾之後一直卡住（GameTest `ready_authority_failure_seals_before_expiry`）。
- 比較器：封存期間當站 Controller 輸出 11。因當站自己的紀錄失效而封存時是 0（未核實的投影），紀錄恢復之後是 11（GameTest：`waiting_authority_invalid_seals_on_entry` 是 0；`prepare_entry_ledger_mismatch_seals_permanent` 修好紀錄之後是 11）。「失效時是 0」使用者 2026-12-08 同意補進 spec（「使用者裁示：投影艙出現時的粒子與佔位致死（2026-12-08）」節第 4 題第 (3) 點）；「恢復之後是 11」是 controller 的讀法。兩者已在 2026-12-08 隨 T12A 的修訂寫入 spec 修訂節 E-5（「失效時是 0」是勘誤句，「恢復之後是 11」標為 controller 的讀法）。
- 從投影艙前往另一個宇宙的旅程期間，同一座艙的原艙與其他投影艙都不能出發：比較器 11，關門看到「這座艙已有旅程進行中」（點門板關門；經 Controller 方塊關門時提示會被蓋掉，見已知限制表），原艙不能拆；旅程結束之後原艙就能出發（GameTest；既有行為，T11 補測試）。
- 旅程中原艙被拆（選門之前或之後都一樣）：旅程照常走完。之後當站與新宇宙的投影艙都不能出發，比較器 0，關門看到「原艙已拆除，這座投影艙不能再出發。」（點門板關門；經 Controller 方塊關門時提示會被蓋掉，見已知限制表）（GameTest；既有行為，T11 補測試）。

還沒做完的：
- 選了「留在當站」的門，整座艙仍會一直忙碌（T12）；投影艙第一次出現時的粒子與佔位致死在 T12A。
- T11 審查的 Minor 大多移到 T12 的 Step 0（見下方「審查」）。其中會改行為的只有 `PRODUCTION-02`：到期時沿用已記下的永久封存原因，退避期內不重判；罕見路徑由「到期之後停在收尾」改成封存。這是 controller 的決定，觸發條件很窄（讀碼推論）。
- 真正停服或當機之後的恢復，目前只有同一個 JVM 的 fixture。plan Task 13 現在只有 `explore-ready-unreadable` 一列，涵蓋曾開通道的讀不到。T11 建議再加兩列：D-33 重啟之後錯配改封，以及 SEALED 已寫、門還沒關就崩潰；這兩列還沒寫進 plan，T13 備稿時決定。T14 沒有封存列。
- feature 分支仍不作試玩版（plan [P-6]）。

- 內容：`3dc04b4..71e6075` 四筆：測試修正 `12ec798`（見下一點）、Step 0 `816cb20`（只改測試）、RED `b27df41`、production `71e6075`。production 只改 `HomePassage.java`，沒有改 T4 檔。從原艙出發（M5）與選 HOME 的回程（M7）不變：回程的 log 43 則代回之後逐字相同（草稿檢查），focused 的 `HomeDoor`、`Passage` 與原生 transfer 族都通過。
- 測試修正 `12ec798`（只改 testmod 7 檔）：等投影艙區塊之前，先同步生成它的 Controller 四周 5×5；靠上電出發的案改等 Controller 完成載入同步。上限、tickLimit、斷言都不變。限制 2 核的量測 14 案次全過，等待由 111～238 tick（7 次逾時）降到 0～2。以兩角度審查 workflow 加驗證代替原定的測試席確認，是 controller 的決定。同 SHA CI 48025702314（attempt 1）全 success。
- Step 0 `816cb20`：上一點審查的兩個 Minor（說明與註解），並刪掉因此重複的 `M7ExploreFixture.generateStation`。
- 新增測試：GameTest 12：封存、重試與解除 8 案（`M7ExploreSealGameTests`，放 `EntryTrip`；使用者 Q2 的選項說明原寫 `ExploreTrip`，改放 `EntryTrip` 是 controller 的決定，2026-12-08 約 01:10 已告知使用者，還沒有回覆），同艙一次一趟與旅程中原艙拆除 4 案（放 `ExploreTrip`）。投影寫入未確認的案改寫成驗封存的列仍收斂。JUnit 4，另把 T10 的 `gateIgnoresAuthority` 由「持續失效只等」改成封存，`technicalWaitBlocksDestinationAndReady` 改成只驗技術等待。十段合計 Windows 223、Ubuntu 54。
- RED 與 mutation：每一步的失敗都和備稿預測相同；同艙一次一趟與原艙拆除 4 案是既有行為，一開始就通過，鑑別力由 mutation 證明。mutation 34 項、41 次，全部由指定的案以指定原因殺掉，41 次還原後的檔案都和原檔逐位元相同。
- focused（`71e6075`）：JUnit 5 類；GameTest `EntryTrip` 14、`ExploreTrip` 9、`HomeDoor` 23、`Passage` 18、`ExploreDoor` 15、`ExploreSelect` 22，各段再以 `-VerifyOnly -SelfTest` 驗過；原生 transfer 族 7 列、14 phase。都 PASS。
- 審查：備稿兩席 規格 C0／I0／M5、測試 C0／I1／M9，都在實作前改完。正式三席（規格、品質 production、品質測試）都是 Approved with minor，Minor 2＋4＋6，沒有 Critical 與 Important。12 項 Minor 中，`TESTS-6` 由 CI 實測結案；`SPEC-01`、`TESTS-5`（驗證 README 的兩處）在本筆文件一起改；其餘移到 T12 的 Step 0，因為改 production 會讓 `71e6075` 的完整回歸作廢，而這些都是防禦分支、字句或測試，測試一併放進同一筆以免多一次 CI。這是 controller 的決定。`PRODUCTION-01`（到期時的封存排在「全員已跨越」之前）原先選 (a)；本筆文件的審查指出 (a) 會讓這個窗口停在收尾，當站紀錄恢復之前沒有原艙的解除路徑，controller 更正為 (b)，保留現行行為，代價列入已知限制表。清單在 M8 SDD `t12/step0-from-t11.md`。
- 完整回歸：`run-all-5b46ebf53b454e09950627753d4dd209`（2026-12-08 19:57:09～23:01:58，3 時 05 分，沒有跨午夜）自然 `END ALL exit=0 HEAD=71e6075…`、`OUTER_EXIT=0`；`summary.json` SHA-256 `D01D9170576E7B84EF187EE037314F053EDDDB71FE39D415B875C363B05E644C`；`m7native=COMPLETE:65`、`m7game` 的 `EntryTrip` 由 6 增為 14、`ExploreTrip` 由 5 增為 9、其他段不變、`m7scale=PASS:15`、`m6=35/35`、`junit=1331`。`m8-accept-check` 正例 `ACCEPT_FAILS=0`；舊值負控 `ACCEPT_FAILS=4`、exit 1。這次比 T10 慢約 39 分（當天機器較慢，同機 focused 也慢約 1.25 倍）。
- 同 SHA CI：run 48054719500（`71e6075`，push）attempt 1，12 個 job 全 success；M7 Main 371、Corridor 325、Select 343、Passage 250、HomeDoor 330、Entry 330、EntryTrip 273、ExploreSelect 377、ExploreDoor 311、ExploreTrip 272、Scale 203 秒；`m7-validation` 約 61 分。`EntryTrip`、`ExploreTrip` 和實作時的外推（一般約 284、262 秒）相近。
- 額度：`71e6075` 的 AccessDenied（2 次）、變慢逾時（1 次）、M5 熔岩（1 次）與 CI 單一 job 重跑（1 次）都沒有動用。
- plan Task 11 的 7 個核取框勾 6 個；S2 寫的是每個方法一步，實際在同一步改完，不勾並在行末註明。
- 驗證 README（`scripts/verification/README.md`）本筆一起改兩處：完整回歸數字那段的「M8 T10 的預期」改成 T11；`EntryTrip` 的 batch 規則補上 `m7_home_explore_seal_<案>_windows`。
- 上一筆文件的同 SHA CI：`3dc04b4` 的 run 48007647653 attempt 1，12 個 job 全 success（`ExploreSelect` 420 秒，在 450 秒回報線以下）。
- 本節文件審查：兩席審查（證據、一致性）C0／I3／M18（M8 SDD `docs-t11/review-workflow.json`），Important 經反駁驗證成立，提交前改完。

## T10 結案（2026-12-08）

狀態：T10（從當站經一般門前往下一個宇宙）以 code pin `3a5dbdf96499c64cc880f8cfd041c6ab9f343950` 結案。

玩家看到的改變：
- 在投影艙選了通往另一個宇宙的一般門之後，全員回到當站。當站的門先變成不能穿過的量子膜，目的地準備好之後才能走過去，通道約開 60 秒。走過去就到下一個宇宙的同一個位置，方向不變，畫面顯示到達提示。
- 原艙沒電、停用或結構不完整都走得完，原艙的方塊與箱子不變（GameTest）。旅程期間原艙與其他投影艙顯示忙碌，不能出發。
- 這座艙去過的宇宙：修好原有的投影艙，艙內的箱子與內容保留（GameTest）。新宇宙，或別座艙發現、這座艙沒去過的宇宙：在同一個位置建立新的投影艙，那裡原有的方塊與箱子會被清掉，物品不會掉出來（沿 M5，見第 10 題的選項說明；「別座艙發現」這一種只有讀碼）。
- 通道開著時，外人按當站的 Controller 或門都沒有作用：按 Controller 最後顯示「艙體的量子通道已開啟，這座艙維持封鎖。」，按門板顯示「這座艙已有旅程進行中」。
- 準備期間斷電會停下來，門打開。恢復供電之後，要有原參與者走出艙外再走進來才會繼續；一直待在艙內不會自己繼續，也沒有提示（沿 M5、M7 的規則）。
- 通道到期、全員都過去了、當站斷電，或參與者親手關門，旅程就結束，艙解除忙碌。參與者關門時門會關上（門口有東西就開著），其他情況門是開的。當站結構壞掉時通道也會結束，但結構恢復之前艙會一直忙碌（見已知限制）。

還沒做完的：選了「留在當站」的門，整座艙仍會一直忙碌（T12）；目的地準備失敗或當站資料失效時只會稍後再試，不封存（T11）。feature 分支仍不作試玩版（plan [P-6]）。

- 內容：`4cc78ba..3a5dbdf` 五筆：RED、production、建 `ExploreTrip` 段、測試修正、審查修正。沒有改 T4 檔。從原艙出發（M5）與 M7 回程的行為不變；從原艙出發與一般門旅程共用的開通道前檢查，抽成同一步。
- 新增測試：GameTest 13（`ExploreDoor` 8、`ExploreTrip` 5）、JUnit 5，改寫 1 個守門案；十段合計 Windows 211。
- mutation：38 項全部由指定的案以指定原因殺掉。其中一項（兩位玩家同時跨越）第一次失敗的原因不對，查出是測試讓兩人差了一個 tick，修測試之後以指定原因殺掉；第一次的 root 保留。
- focused（`3a5dbdf`）：JUnit 8 類、十段 211 案、M5 GameTest 都 PASS；建段定向四案如預期。2026-12-08 11:12 的第一輪在 `99c136d` 開始，11:17 被藍畫面打斷，不採計。
- 審查：草稿 C0／I2／其餘 Minor；正式 規格 C0／I0／M1、品質 production C0／I0／M4、測試 C0／I1／M3；Important 是上面那個差一個 tick 的測試，推論正常程式也會偶發失敗。全部改完，修正後這一案連跑 8 次通過；production、測試兩席窄審都是 C0／I0／M0。
- 完整回歸：`run-all-abe44418d1894cd38d244cc39f450d3d`（2026-12-08 12:38:53～15:04:29，2 時 26 分，沒有跨午夜）自然 `END ALL exit=0 HEAD=3a5dbdf…`、`OUTER_EXIT=0`；`summary.json` SHA-256 `915B74D9CFE64DACA791B02E214B97CED2A94267FAA9EBFB3D94F5BDD88578CA`；`m7native=COMPLETE:65`、`m7game` 的 `ExploreDoor` 由 7 增為 15、最後多 `ExploreTrip:5`、其他段不變、`m7scale=PASS:15`、`m6=35/35`、`junit=1327`。`m8-accept-check` 正例 `ACCEPT_FAILS=0`；舊值負控 `ACCEPT_FAILS=4`、exit 1。
- 同 SHA CI：run 47984443632，attempt 2 的 12 個 job 全 success（Ubuntu 2 個未採計）。attempt 1 唯一失敗的是 Windows `m7-validation` 的 Entry 段：兩個既有案在旅程開始之前等投影艙區塊就緒，用滿 200 tick 逾時，和 T9 那次同一類，T9 只修了第一案。依「單一 job 有環境證據可重跑一次」，13:13 只重跑這個 job；依據是這個 commit 第一次失敗、log 多次落後（最多 14.9 秒，兩案失敗前各有 6.5、5.4 秒），而且兩案之前都通過、T10 沒有改到。把它算成環境證據是 controller 的判斷，不是使用者裁示；attempt 1 的原判保留。事後看，attempt 2 的機器差不多慢但通過（同類等待最高 128／200），程式相同的 `a27d711` 在較快的機器上只用 54～56，所以推論仍是 200 tick 有時來不及生成區塊。同類等待一次修完的測試修正排在 T11 之前。attempt 2 各段：M7 Main 377、Corridor 333、Select 331、Passage 247、HomeDoor 361、Entry 358、EntryTrip 174、ExploreSelect 396、ExploreDoor 294、ExploreTrip 182、Scale 292 秒；default GameTest（attempt 1）649 秒。
- 額度：`3a5dbdf` 的 AccessDenied（2 次）與變慢逾時（1 次）都沒有動用；CI 單一 job 重跑（1 次）已用。
- 2026-12-08 11:17 電腦藍畫面（0x0000003B）。Windows 的錯誤報告把這次與 2026-10-16、11-30、12-07 的藍畫面歸到 `WiseTDIFw64`（Wise 系列軟體的驅動程式），推論和測試無關；使用者 11:38 回覆已解除安裝 Wise System Monitor、還沒重新開機。工作樹、git 與紀錄檔核對後都完整。
- plan Task 10 的 8 個核取框勾 5 個；S2、S4、S5 的做法和寫法有差異，不勾並在行末註明。
- 還沒有實跑的路徑：一般門旅程在真正停掉伺服器或當機之後的恢復，只有讀碼，原生列在 T13、T14。
- `m7-validation` 這次約 60 分，push 與重跑 CI 改成避開本機 06:45～08:00（controller 的執行規則，不是使用者裁示；取代 T9 節的 07:00～08:00）。
- 上一筆文件的同 SHA CI：`a27d711` 的 run 47988133485 attempt 1，12 個 job 全 success（程式和 `3a5dbdf` 相同）。
- 本節文件一席審查：C0／I4／M5（M8 SDD `docs-t10/review.md`），都在提交前改完；Important 是「玩家看到的改變」有三處和程式不符，以及一個核取框不該勾。加入 CI 結果與使用者裁示之後，同席窄審 C0／I2／M4，同輪改完。

## 使用者裁示：投影艙出現時的粒子與佔位致死（2026-12-08）

題目與選項由 controller 撰寫，使用者以 AskUserQuestion 作答。原文檔：M8 SDD `user-m8-projection-crush-ruling-20261208.md`。

### 起因：使用者 13:47 的原話
「好，到目前我的設想玩法，多人模式AB玩家在主世界蓋兩個盒子AB分別鄰近，然後先使用A盒子穿越幾個世界然後其中B玩家回去主世界A玩家先在旁邊等，B玩家回去用B盒子也穿越幾個世界此時A盒子玩家世界還沒有B盒子過去，假如B玩家此時到A玩家等待的世界應該會看到B盒子投影坍縮在原主世界在A盒子旁邊的位置。A玩家看到B盒子憑空出現(可加一點粒子特效)佔據空間，如果任何玩家物品生物在投影位置會死亡」

### 1. 死者的物品
題目：「投影艙第一次在某個世界出現時，站在那個位置的玩家會死。他身上的物品要怎麼處理？」
使用者選：「照一般死亡掉落，可撿回（建議）」
選項說明：「玩家死亡、重生照原版規則，身上物品掉在剛出現的投影艙裡，可以進去撿。原本就掉在地上的物品和生物直接消失。誤站的代價較小。」
未選：「連同身上物品一起消失」（說明：「最符合「空間被佔據」的設想，但身上裝備全部拿不回來。伺服器開啟死亡保留物品時，仍照原版保留。」）

### 2. 預警
題目：「投影艙出現之前，要不要先給附近的玩家警告？」
使用者選：「沒有預警，直接出現」
選項說明：「出現的瞬間有粒子特效，但來不及躲，站在那裡就會死。」
未選：「先出現粒子和聲音約 3 秒（建議）」（說明：「那個 7×7×7 的範圍先冒出粒子和聲音，約 3 秒後投影艙才出現，還在裡面的才會死。多人伺服器上比較不會被人拿來害人。通道開啟會晚約 3 秒。」）

### 3. 時機
題目：「這個新功能（粒子特效和佔位致死）什麼時候做？M8 還剩 T11～T15。」
使用者選：「M8 內，T12 之後加一片（建議）」
選項說明：「和 M8 一起驗收、一起做人工試玩，不用之後再跑一輪完整流程。M8 估計多半天到一天。從原艙出發和從投影艙出發都會套用。」
未選：「M8 完成後再做」（說明：「M8 照原計畫收尾，比較早能合併和試玩。這個功能排到下一階段，期間維持現在的行為：有玩家站著就一直等。」）

### 4. T12 前的 4 處 spec 字句
題目：「T12（選「留在當站」的門）開工前，有 4 處規格文字要修正，都不改遊戲行為：(1) 一項驗收的檢查時間點，原本寫的時間點實際走不到，改成「全員已回到當站、還沒進下一步時」；(2) 補寫：選定門後，還沒送回的人看不到「候選已鎖定」提示；(3) 補寫：當站資料失效而封存時，比較器輸出是 0；(4) 補寫：確定前往時會送一次塌縮提示。同意嗎？」
使用者選：「4 處都同意（建議）」
選項說明：「只讓規格文字和實際行為一致。第 1 處會改驗收的時間點，檢查的內容不變。」
未選：「先不要改」（說明：「T12 會先停著，等你看過再決定。」）

### 5. 使用者 13:57 的更正（原話）
「創造旁觀模式也會死，可先加粒子但是保留未來會加入音效」
（回覆 controller 13:56 列出的四項預設：只有第一次出現致死；生存、冒險會死，創造、旁觀不會；生物和物品含船、礦車、畫、展示框、盔甲座；只加粒子、不加聲音。）

### controller 的讀法（不是使用者裁示；設計時採用，可更正）
- 只有第一次出現（FIRST_WRITE）會致死；再次造訪的修復不致死，仍不把方塊寫在玩家身上。
- 所有模式的玩家都死亡（依第 5 節的更正，含創造與旁觀）。
- 「原本就掉在地上的物品和生物直接消失」讀成：範圍內所有非玩家實體都移除、不掉落，包括載具、畫、物品展示框、盔甲座。
- 玩家死亡掉落的物品不算「原本就在地上」，要留得住、撿得到。
- 這次只做粒子，音效留給以後；程式把「出現的特效」收在一處，之後加音效不必改流程（依第 5 節）。
- 同一座投影艙只致死一次：寫入重試或當機後重做，不再殺後來走進去的人。

## T12A 待使用者知悉（controller）

2026-12-08 寫入 T12A 的 spec 修訂時整理。下列各點照「使用者裁示：投影艙出現時的粒子與佔位致死（2026-12-08）」節的裁示與 controller 的讀法（spec 修訂節 R-1～R-5），加上原版規則就有答案；這是 controller 的整理，不是使用者裁示，也不另請使用者裁示，下次回報時順帶告知使用者。規則與理由見 binding spec 文末的「修訂」節。寫入時 T12A 還沒有實作，各點是讀碼與設計推得，T12A 結案時依實測更正。

1. **旁觀者也會死，但背包裡的東西不掉**：照原版，重生時原樣帶回。游標上拿著的物品照原版會掉出來，落在投影艙裡。創造模式的玩家照常掉落。
2. **下列東西會永久消失，也沒有死亡訊息**：
   - 寵物、取了名字的生物、展示框；
   - 所有載具裡的物品，包括箱子礦車、漏斗礦車、箱子船；
   - 盔甲座身上的裝備，以及生物手上拿的、身上穿的裝備；
   - 範圍內原本就掉在地上的物品，包括剛死的人掉出來的。剛死不到一秒的人，游標與合成格裡的東西會掉在外殼裡，被推出艙外。
3. **極限模式的伺服器**：被壓死就等於直接出局。這是原版規則，不另外處理。
4. **撿回物品有時間限制**：物品照原版 5 分鐘後消失。如果床或重生錨在別的世界，玩家會在那裡重生，要撿回物品就得再去那個宇宙一趟；這種情況通常只有在場的隊友來得及代撿。
5. **少數情況會等人離開，不會壓死人**：
   - 投影艙已經出現過、但存檔失敗要重寫的時候；
   - 再次造訪時要補外殼，剛好有人站在缺口上。

   例外：如果伺服器剛好在投影艙出現、還沒存檔的那一瞬間當機，世界會退回出現之前，之後投影艙會再出現一次，那時站在那裡的人會死。存檔失敗、正在等重試的期間，這段空窗比較長。
6. **投影艙重新出現時，上一批死者的東西會消失**：只有在其他模組出錯，或投影艙完成之前 Controller 被拆掉時才會發生。這時投影艙會再當成第一次出現寫一次，上一批死者留在艙內、還沒撿走的物品會一起被移除，拿不回來；那時站在裡面的人也會再死一次。
7. **存檔失敗後的空窗**：投影艙出現之後存檔失敗、正在等重試的期間，如果死者重生並登出，伺服器又在下一次存檔之前當機，掉在艙內的物品會隨世界退回而消失。原版「死掉、登出、再當機」也是同樣的結果。
8. **死亡訊息的字句**由 controller 撰寫：「%1$s 被憑空出現的投影艙壓死了」。
9. **單人或區網的主機玩家**：被壓死之後、下一次存檔之前，如果遊戲當機，他會帶著原本的物品活著回來，投影艙裡另外還有一份，東西不會遺失。專用伺服器沒有這個問題。

T12A 結案時（2026-12-09）依實作核對，沒有需要更正的點：第 1 點（旁觀者背包不掉、游標上的會掉，創造模式照常掉落）、第 2 點的載具內容（箱子礦車與裡面的鐵錠）與地上原有的物品（煤炭）、第 8 點的字句都有 GameTest 或 JUnit；spec 修訂 R-1 第 7 點的正在死亡的大史萊姆與分裂體也有 GameTest。死亡畫面上的訊息要人工試玩看（伺服器端只驗死後沒有送出會換掉死亡畫面的關閉畫面封包，見 M8 note 的 T12A 結案節）。第 2 點的寵物、取名生物、展示框、裝備與最後一句，以及第 3～7、9 點，仍是讀碼與設計推得。結案時另列的三項限制（死者的經驗可能併進舊經驗球、村民的 POI、寫入失敗時已寫的格在人身上）見「M8 已知限制與技術債」節。

## T9 結案（2026-12-08）

狀態：T9（一般門旅程的收尾）結案。production 的最後一筆是 `24bfd1f8d48aa1d29c4ce7dbd57936827ea3f1a3`，完整回歸在這裡跑；最後一筆 `4cc78ba053da084c7a55cfdd69ae51503c0a82d7` 只改測試，同 SHA CI 採計這一筆。`HomeClosure` 可以收「經一般門前往另一個宇宙」的列：到期、全員跨越、參與者關門、當站停止、重啟後關閉，改門、存檔、留收據、解除佔用的次序和 M7 相同；「量子通道已關閉。」只在通道開著時結案才送（controller 的讀法，見 plan Task 9 補充）；原艙停用或拆除不影響這種旅程；留在當站（SOURCE）的列不在這裡結案。已選回家門的列行為不變。

玩家這一片還看不到新東西：一般門的通道要到 T10 才會開，目前只有測試能把旅程推到那個階段。選了一般門之後整座艙仍會一直忙碌，feature 分支不作試玩版（plan [P-6]）。

- 內容：`c876916..4cc78ba` 六筆：Step 0（T8 審查 3 件 Minor）、RED、production、建 `ExploreDoor` 段、T9 審查 Minor（只改註解與 README）、Entry 段首案的測試修正。T4 檔只改使用者已同意的 `HomeClosure.java`。
- 新增測試：GameTest 7、JUnit 5；`ExploreDoor` 段 7 案，九段合計 Windows 198。RED：JUnit 5 案中 4 案、GameTest 7 案中 5 案先以具名原因失敗；另 3 案一開始就通過，是守門，由 mutation 證明有用。測試裡的「重啟」是在同一個伺服器內再執行一次正式的開服掃描。
- mutation：23 項（28 次執行）全部由指定的案以指定原因殺掉。
- focused（`333b564`；和 `24bfd1f` 只差註解與 README）：JUnit 4 類、九段 198 案都 PASS；M7 原生列 ordinary 13、restart 4、ready-unreadable 2 都 PASS（證明回家列在真正重啟下不變；一般門列還沒有原生列）；建段定向四案（正例、drop、`Final` 正例、缺段負例）如預期。第一次建段定向的 drop 案被 implementer 自己的比對腳本誤記為不符（沒先去掉錯誤輸出的色碼），修腳本後四案重跑，第一次的 root 保留；tracked 的驗證腳本沒有因此修改。
- 審查：草稿 C0／I0／M5；正式 規格 C0／I0／M1、品質 C0／I0／M2（兩席的 README 那一項相同），都在 T9 內改完。
- 完整回歸：`run-all-c4976dd2a0e24afe805f0f89c86afebb`（2026-12-08 07:26:12～09:39:36，2 時 13 分）自然 `END ALL exit=0 HEAD=24bfd1f…`；`summary.json` SHA-256 `1B7BBECDF038436687E5C1E1F6C2355424C991647B1A4B2B326CC82A45E4F504`；`m7native=COMPLETE:65`、`m7game` 多 `ExploreDoor:7`、其他段不變、`m7scale=PASS:15`、`m6=35/35`、`junit=1322`。`m8-accept-check` 正例 `ACCEPT_FAILS=0`；舊值負控 `ACCEPT_FAILS=4`、exit 1。
- CI 47944314962（`24bfd1f`）FAIL，兩次的原判都保留，失敗都在 Windows `m7-validation` 的 Entry 段，其他 11 個 job success：
  - attempt 1：該段 23:56～00:02（UTC）跨過 CI 機器的午夜，log 換檔，`m7-ci-gametest.ps1` 只讀 `latest.log`，報 `M7_RUNTIME_MODS`；22 案其實全過。依「單一 job 有環境證據可重跑一次」只重跑這個 job；把跨機器午夜算成環境證據是 controller 的讀法（不是使用者裁示；2026-12-08 08:22 在對話中告知使用者，尚未回覆）。
  - attempt 2：M7 既有案 `door_close_tells_chamber_busy_only_when_other_end_busy` 在開頭等投影艙區塊就緒，用滿 200 tick 逾時，當時還沒有旅程。它是該段第一案，同一個等待在之前 5 次執行（含 attempt 1）用了 126～159，本機 29～43。使用者的規則是「第二次或追不到環境證據就停下」；controller 把「停下」讀成這個 commit 不再重跑，改修測試準備，以新 commit 的 CI 判定（不是使用者裁示；2026-12-08 09:20 告知修法、10:17 在對話中說明這個讀法，使用者尚未回覆）。
- Entry 段首案的測試修正（`4cc78ba`，只改 testmod；controller 的決定，不是使用者裁示）：原因（推論）是 200 tick 在測試伺服器上約 4～5 秒就跑完，生成周圍區塊也差不多要這麼久，隨地形與機器起伏，所以偶爾來不及；attempt 2 的機器沒有特別慢（Entry 段 329 秒，和通過的 47933592810 相同）。修法是先把投影艙周圍 5×5 區塊生成好再開始等，等待上限、斷言、案數都不變。本機把測試限制在 2 個邏輯核心、只跑這一案：修正前 4 次有 3 次逾時，簽章和 CI 相同；修正後 4 次都通過，等待用 0 tick（先生成花 3.3～6.1 秒）。一般條件下 Entry 整段 22 案加 `-VerifyOnly -SelfTest` 都通過。一席審查 C0／I0／M0（和本節文件同一席）。
- 同 SHA CI：`4cc78ba` 的 run 47968865337 attempt 1，Windows 10 個 job 全 success（Ubuntu 2 個也 success，未採計）；default GameTest 727 秒；M7 Main 303、Corridor 281、Select 254、Passage 211、HomeDoor 266、Entry 265、EntryTrip 132、ExploreSelect 288、ExploreDoor 132、Scale 249 秒。修正的那個等待在這次 CI 用 0 tick（先生成 1.7 秒）。
- 到腳本的限制修好之前，push 與重跑 CI 都避開本機 07:00～08:00（UTC 午夜前一小時；`m7-validation` 目前約 53 分，段數增加後要提早；controller 的執行規則，不是使用者裁示）。
- 額度：`24bfd1f` 的 AccessDenied（2 次）與變慢逾時（1 次）都沒有動用；CI 單一 job 重跑（1 次）已用。
- plan Task 9 的 6 個核取框全勾；S1、S3、S4、S5 和寫法不同的地方註明在行末。
- 還沒有實跑的路徑：一般門列在當站沒載入時取收尾票，只由讀碼確認和 M7 共用；真正停掉伺服器的驗證在 T13、T14。
- 上一筆文件的同 SHA CI：`c876916` 的 run 47933592810 attempt 1，12 個 job 全 success；這次的機器偏慢，M7 各段最高是 Main 371 秒。
- 本節文件一席審查：C0／I1／M4（M8 SDD `docs-t9/review.md`），都在提交前改完；Important 是限制表原寫「修好當站才會收尾」，但投影艙的外殼受保護，玩家補不回去。加入 CI 失敗與測試修正之後，同席續審 C0／I1／M4，同輪改完；Important 是沒有交代「第二次失敗就停下」的規則怎麼處理。

## T7、T8 結案（2026-12-08）

狀態：T7（投影走廊發佈以當站為準的候選）以 code pin `caeda57924938fcd27c96d3520a56dad6a095f00`、T8（一般門選定與 HOME 占住）以 `a18d2a4f006d0d1d39c1b13a6270b93ba5557626` 結案，各自有完整回歸。選了一般門之後整座艙會一直忙碌，要到 T10（前往另一個宇宙）或 T12（留在當站）才走得完，feature 分支仍不作試玩版（plan [P-6]）。

玩家看到的改變：
- 投影走廊裡 HOME 門以外的側門都是候選門，內容以當站宇宙與出發當下為準；產生不了或寫不進存檔的門先不能選，稍後自動重試（一條走廊最多 4096 扇，滿了就不再出現新門），HOME 門不受影響（寫入結果不明的例外見已知限制）。
- 一般門可以選定。有人點了 HOME 門、還在檢查原艙時，其他人點任何門會提示「已有人在選回家門」。選一般門時寫入沒有成立，提示「選門沒有完成，請稍後再點一次門。」，一般情況下不會整組送回（寫入結果不明或被隔離時依 spec 7.4：前者要等下一次存檔才點得成，後者整組回當站）。選定之後，點門者看到「量子候選已鎖定，等待塌縮」，全員回到當站。
- 原艙已拆除時點 HOME 門會說明原因（原本沒有反應），一般門仍可以選。

| | T7 | T8 |
| --- | --- | --- |
| 內容 | `69d32b5..caeda57` 四筆：Step 0、RED、production、建 `ExploreSelect` 段 | `caeda57..a18d2a4` 三筆：Step 0、RED、production |
| 新增測試 | GameTest 6、JUnit 6 | GameTest 16、JUnit 1，延伸 1 案；`ExploreSelect` 共 22 案 |
| mutation | 21 項全殺 | 32 項（33 次執行）全殺 |
| 審查 | 草稿 C0／I1／M8；正式 規格 C0／I0／M2、品質 C0／I0／M2（production 1、測試 1） | 草稿 C0／I0／M5；正式 規格 C0／I0／M0、品質 C0／I0／M3（production 1、測試 2） |
| focused | JUnit 3 類、八段 175 案、M4 normal 13 案；原生 corridor 10 列、transfer 7 列、entry 1 列（12-07 22:26 因 AccessDenied 停下，12-08 凌晨補完） | JUnit 4 類、`Select`、`Corridor`、`ExploreSelect`、`Entry` 四段、M4 normal 13 案 |

- T7 的每 tick 成本：一次 tick 約 7 次整列比較，357 筆由 1.46～1.48 ms 降到 0.41～0.52 ms，1000 筆由 4.05 ms 降到 1.19 ms（判準 1、2.5 ms）。
- T7 完整回歸：`run-all-8f03d769d13d46d2bfb0a2625d5b9cdb`（2026-12-08 02:25:43～04:23:25，1 時 58 分）自然 `END ALL exit=0 HEAD=caeda57…`；`summary.json` SHA-256 `17B596CB990443B01293AF23AE4F34D8BFFE86946F939CA07DB8524575033BD8`；`m7native=COMPLETE:65`、`m7game` 多 `ExploreSelect:6`、其他段不變、`m7scale=PASS:15`、`m6=35/35`、`junit=1316`。`m8-accept-check` 正例 `ACCEPT_FAILS=0`；舊值負控 `ACCEPT_FAILS=4`、exit 1。
- T8 完整回歸：`run-all-94be2a9773244f5da37d24cd952183ea`（2026-12-08 04:24:06～06:22:50，1 時 59 分）自然 `END ALL exit=0 HEAD=a18d2a4…`；`summary.json` SHA-256 `898CC2F56D6515B7570C4C88B5D78B893E8AE162B77EB32E098BDB4D91E28891`；`m7native=COMPLETE:65`、`m7game` 的 `ExploreSelect` 由 6 增為 22、其他段不變、`m7scale=PASS:15`、`m6=35/35`、`junit=1317`。`m8-accept-check` 正例 `ACCEPT_FAILS=0`；舊值負控 `ACCEPT_FAILS=4`、exit 1。
- T7 同 SHA CI：run 47850356186 attempt 1，Windows 10 個 job 全 success（Ubuntu 2 個也 success，未採計）；default GameTest 1127 秒；M7 Main 301、Corridor 256、Select 250、Passage 200、HomeDoor 243、Entry 247、EntryTrip 125、ExploreSelect 160、Scale 245 秒。
- T8 同 SHA CI：run 47862891710 attempt 1，Windows 10 個 job 全 success（Ubuntu 2 個也 success，未採計）；default GameTest 1292 秒；M7 Main 314、Corridor 250、Select 285、Passage 197、HomeDoor 271、Entry 267、EntryTrip 131、ExploreSelect 287、Scale 275 秒。
- 額度：`caeda57` 的 AccessDenied 額度 4 次（使用者 2026-12-07 加 2 次）用 3 次、剩 1 次，都用在 focused；變慢逾時（1 次）沒有動用。`a18d2a4` 的 AccessDenied（2 次）與變慢逾時（1 次）都沒有動用。
- 2026-12-07 23:32 電腦藍畫面（0x000000D1，驅動程式；2026-11-30 08:45 也是同一個代碼），打斷 T8 的 mutation 與一個審查角度。工作樹留著當時那一項變異，controller 以變異前的備份逐位元還原並核對 SHA-256；中斷的那一次不採計，其餘在午夜後補跑。審查缺的測試角度另派一席完成。
- plan Task 7 的 7 個核取框全勾；Task 8 勾 6 個，S2 的做法和寫法有差異，不勾並在行末註明。
- controller 在 T7、T8 結案與 T9～T12 備稿時的決定（不是使用者裁示）寫在 plan 變更紀錄「T7、T8 結案與 T9～T12 備稿時的調整」。
- 上一筆文件的同 SHA CI：`13c508f` 的 run 47887988939 attempt 1，12 個 job 全 success。
- 本節文件一席審查：C0／I1／M8（M8 SDD `docs-t78/review.md`），都在提交前改完；Important 是「已告知使用者」缺少紀錄，從對話紀錄查到原文後補記。

## T6 結案（2026-12-08）

狀態：T6（從投影艙同步出發、Dead Chamber）結案，code pin `69d32b540cb5a0e7f0cab98d8b3197d6da4937fa`。這是 M8 第一個改變玩法的 task；在這個 pin，走廊裡的一般門還沒有候選（T7）、不能選（T8），所以 feature 分支仍不作試玩版（plan [P-6]）。

玩家看到的改變：
- 投影艙自己有電、封艙、全員有藥效時，關門就直接出發（使用者 2026-12-06 第 9 題）。出發時不檢查原艙，不顯示「正在檢查原艙…」，也不會再因檢查沒過而要重新開關門。原艙沒電、停用、結構不完整或區塊沒載入都不影響出發；點 HOME 門時才檢查。
- 原艙的紀錄不在或已拆除時，投影艙不能出發（第 7 題），比較器 0，關門時提示「原艙已拆除，這座投影艙不能再出發。」；無法確認時提示「無法確認這座投影艙的身分，不能出發。」。用 Controller 關門時，提示會被蓋掉（見已知限制）。
- 投影走廊的其他門位由牆變成門，在這個 pin 點了沒有反應（T7 發佈、T8 才能選）。
- 旅程進行中的存檔含 RecordVersion 3，M7 build 不能開（spec 7.2，推論）。
- 從原艙出發的行為不變。

證據：
- 內容：`1f7d66b..69d32b5` 四筆。`df8d109` 是 Step 0（T5 審查 Minor，只改 Javadoc）；`80fa42f` 是 RED；`8594a68` 是 production；`69d32b5` 改寫受影響的既有案例（依 spec 第 13 節與勘誤 E-1、E-2）。共 33 檔，沒有 T4 檔。
- 測試：新增 GameTest 9 案（暫放 `Entry` 段）與 JUnit 3 案，依 spec 第 13 節移除 3 案，`Corridor` 37→36、`Entry` 15→22。V02、V03、分類 JUnit（3 案中 2 案，另 1 案是守門）與「reload 失敗後仍能出發」都先以具名原因失敗、之後通過；V10 三案與 V17 一案在同步出發之後才寫，沒有 RED，其中重新登入與走廊死亡兩案也沒有對應的 mutation。mutation 13 項（plan 表 5、plan 補充與追加 8）都被指定的案殺掉並逐位元還原。乾淨 pin 的 focused：4 個 JUnit 類別、七段 GameTest、原生 entry 1 列、transfer 7 列、corridor 10 列，各自的 SelfTest 也通過。`Entry` 段多了 7 案，同一種量法 102 秒變 95 秒（移除的案要等滿 200 tick，推測）。
- 審查：草稿審查四個角度 C0／I1／M9：Important 與 8 項 Minor 在實作前改好，1 項 Minor 列已知限制；正式審查規格席「符合」C0／I0／M2，品質席 Approved（production 角度 C0／I0／M0、測試角度 C0／I0／M4）。5 項 Minor 併入 T7 的 Step 0，1 項（根目錄 README）加進 T15。
- 本機完整回歸：第 1 次 `run-all-fffea890bcae48e1874dca700b8578f8`（2026-12-07 20:58:21 啟動、21:16 停在 m5-gametest）FAIL，原判保留：M5 60 案只有 `prepare_seals_a_conflict_when_another_chamber_completed_an_overlapping_projection` 失敗，唯一起點是 21:15:27 真實的 AccessDenied（`quantumchamber_projections.dat`），和 T6 的程式無關。依規則換新 root 重跑，並因跨午夜的規則排到午夜之後：`run-all-66459dfaf74744d7a5ed858543598b22`（2026-12-08 00:09:25～02:11:34，2 時 02 分）自然 `END ALL exit=0 HEAD=69d32b5…`；`summary.json` SHA-256 `555EB4F7186159AD90C2D67DBE0D120D2B89D52239C562A2F9AC257F7F095406`；`m7native=COMPLETE:65`、`m7game` 的 `Corridor` 37→36、`Entry` 15→22、其他段不變、`m7scale=PASS:15`、`m6=35/35`、`junit=1310`。`m8-accept-check` 正例 `ACCEPT_FAILS=0`；舊值負控 `ACCEPT_FAILS=4`、exit 1。
- 同 SHA CI：run 47822471845 attempt 1，Windows 10 個 job 全 success（Ubuntu 2 個也 success，未採計）；default GameTest 881 秒；M7 Main 316、Corridor 248、Select 267、Passage 194、HomeDoor 296、Entry 244、EntryTrip 123、Scale 229 秒。
- 額度：`69d32b5` 的 AccessDenied 用 1 次、剩 1 次；變慢逾時（1 次）沒有動用。
- plan Task 6 的 9 個核取框勾 8 個；S6 的做法和寫法有差異，不勾並在行末註明。
- controller 在 T6 結案時的決定（不是使用者裁示）寫在 plan 變更紀錄「T6 結案時的調整」。
- 上一筆文件 `1f7d66b` 的同 SHA CI：run 47814201330 attempt 1，12 個 job 全 success。
- 本節文件一席審查：C0／I1／M7（M8 SDD `docs-t6/review.md`），都在提交前改完；Important 是 plan Task 6 的 S6 原本誤勾。加入第 1 次回歸與 AccessDenied 調查之後，同席窄審 C0／I1／M4（`docs-t6/review2.md`），同輪修；Important 是起因寫得比證據多。

## 測試期間 AccessDenied 的調查（2026-12-07）

M5 起記為「外部持有者未查明」的 Windows 原子移動 AccessDenied，2026-12-07 晚上 70 分鐘內出現 4 次（T6 回歸 1 次、T7 focused 3 次）。controller 以同樣的「寫暫存檔 → 替換 → 讀回」做對照（M8 SDD `diag-ad/README.md`、`probe2.py`）：

| 輪 | 位置 | 條件 | 替換次數 | 被拒 |
| --- | --- | --- | --- | --- |
| 1（同時） | M8 工作樹的 `run/` | Gradle daemon 在 | 121,514 | 37 |
| 1（同時） | `Documents` 內、專案資料夾外 | 同上 | 125,116 | 0 |
| 1（同時） | `%TEMP%` | 同上 | 124,175 | 0 |
| 2（同時） | `run/` | daemon 在 | 104,265 | 18 |
| 2（同時） | `run/…/.git/objects/` | daemon 在 | 86,900 | 9 |
| 3 | `run/` | daemon 停掉 | 111,688 | 17 |
| 4（同時） | `run/` | daemon 停掉 | 115,719 | 20 |
| 4（同時） | `run/…/.git/objects/` | daemon 停掉 | 107,310 | 11 |

第 1 輪、下面的檔案操作數與輪詢測試的原始輸出沒有保留，數字取自當時的紀錄；其他輪的輸出在 `diag-ad/`。

- 被拒的都是 Windows 錯誤 5，約五十毫秒內第一次重試就成功。另以「只讀屬性、共享全開」的方式輪詢目標檔，1,889 次替換有 1,418 次先被拒：有人在那一瞬間開著目標檔就足以造成。
- 第 1～4 輪（排除之前）：失敗只出現在專案資料夾內，所以不像是 Defender 掃描或 Windows 搜尋索引（專案外的 `Documents` 是 0）。最可能是監看專案資料夾的程式，這是推測：在專案內寫檔時，Gradle daemon 的檔案操作是 576,543 次、專案外 576 次，VS Code 是 234,672 對 340（兩輪合計）。還沒有抓到是哪一個：失敗當下查占用程式都是空的；停掉 Gradle daemon 後，條件相同的對照沒有下降（第 2、4 輪）；VS Code 預設不監看的 `.git/objects` 路徑下也有失敗。第 5 輪專案外有 3 次，所以不能完全排除 Defender 或索引。
- 措施只影響測試環境：controller 啟動 focused 與完整回歸時設 `GRADLE_OPTS=-Dorg.gradle.vfs.watch=false`（controller 的決定，不改 repo；對失敗率的效果沒有證實）；VS Code 的排除由使用者同意，見下一點。production 不加重試、不動 Defender 與索引的裁示（2026-10-21）不變。
- 使用者裁示（2026-12-07 22:57，主 chat，原話）：「兩個都同意，T7 再給 2 次，VS Code 也排除」。原文檔 M8 SDD `user-m8-accessdenied-ruling-20261207.md`。回應的兩題由 controller 撰寫：
  1. 「T7 這個版本要不要再給 2 次重跑額度？我建議給。三次失敗都能追到這個問題，T7 的審查和一般測試都已通過，只差三組重啟測試和完整回歸。」
  2. 「可以讓 VS Code 不監看測試資料夾嗎？我建議可以。做法是在專案的 `.vscode/settings.json` 排除 `run` 和 `.superpowers`，不提交到 git。影響是這兩個資料夾有變動時，VS Code 不會自動更新。」
- 提問時 controller 對使用者說「主要起因」已查到、Gradle 是第一個來源、停掉後約降三分之一。這個說法沒有證據（混用了條件不同的一輪），文件審查指出後更正，約 23:14 在對話中告知使用者。加額度的依據是三次都是真實的 AccessDenied，這一點不變。
- controller 的讀法（不是使用者裁示）：「T7 這個版本」是 `caeda57`，重跑額度由 2 次加為 4 次，focused 與完整回歸共用，22:26 失敗後的重跑是第 3 次；其他 pin 仍是 2 次。設定檔在主 checkout 的 `.vscode/`，目錄內的 `.gitignore` 讓它不進 git。
- 排除 VS Code 之後再量（第 5 輪，23:50～23:53，VS Code 因電腦重啟重新載入設定，Gradle daemon 不在，四個位置同時執行，原始輸出 `diag-ad/round5.out`）：

  | 位置 | 替換次數 | 被拒 |
  | --- | --- | --- |
  | `run/`（已排除） | 91,036 | 0 |
  | `run/…/.git/objects/`（在排除範圍內） | 90,805 | 0 |
  | 工作樹 `.gradle/`（專案內、沒有排除） | 91,011 | 56 |
  | `Documents` 內、專案資料夾外 | 76,634 | 3 |

  同時、同條件下，排除的路徑 0 次、沒排除的 56 次，而 `run/` 在排除之前每一輪都有失敗。所以排除設定有效，專案內的失敗主要來自會遵守這個設定的監看，最可能是 VS Code 自己的檔案監看（沒有直接抓到占用者）。專案外也有 3 次，另有少量不明來源，之後仍可能偶爾發生。
- 玩家的世界一般不在開發資料夾內，遇到的機會應該低很多（推論）。

## T5 結案（2026-12-07）

狀態：T5（投影走廊的「HOME 門＋候選門」幾何模式）結案，code pin `7eeec28924441d839028c42a27b6e86e53ecc6ce`。還沒有 production 流程使用新模式，玩法沒有改變；T6 開始使用。

- 內容：`edfeab3..7eeec28` 三筆。`2078127` 是 Step 0（T4 審查 Minor，行為與數值不變；四段長測試由 Main 移到 Scale）；`f314e4d` 是 RED；`7eeec28` 讓走廊在 reservation 時決定幾何模式、之後不變，開服重建依列的版本選模式。M7 模式與從 A 出發的走廊逐格 hash 不變。
- 測試：新增 JUnit 7 案（Main 6、Scale 1）。mutation 10 項（plan 3＋追加 7，其中 1 項是 GameTest）都被指定的案殺掉並逐位元還原；Step 0 搬動測試之後，T4 的 m5、m10、m11 重跑並被殺掉。focused：8 個 JUnit 類別與 M7 `Corridor`、`Select`、`Scale`、`Main` 段全過。Main 段的 JUnit 本機由 23.3 秒降到 11.6 秒。
- 審查：草稿審查三個角度 C0／I0／M3，併入；正式審查規格席 C0／I0／M0、品質席 Approved C0／I0／M3（都是註解，併入 T6 的 Step 0）。
- 本機完整回歸：`run-all-aa345ecc1020450185a70df9c318ad8d`（17:34:36～19:50:21，2 時 16 分，沒有跨午夜）自然 `END ALL exit=0 HEAD=7eeec28…`；`summary.json` SHA-256 `35526204ECE66D10F3BFB1BC61E598880C291CEEBA4600F4337E0546A40F2E90`；`m7native=COMPLETE:65`、`m7game` 七段案數不變、`m7scale=PASS:15`、`m6=35/35`、`junit=1307`。`m8-accept-check` 正例 `ACCEPT_FAILS=0`；舊值負控 `ACCEPT_FAILS=4`、exit 1。
- 同 SHA CI：run 47789605887 attempt 1，Windows 10 個 job 全 success（Ubuntu 2 個也 success，未採計）；default GameTest 1412 秒；M7 Main 367、Corridor 330、Select 315、Passage 242、HomeDoor 326、Entry 222、EntryTrip 155、Scale 186 秒。
- 額度：`7eeec28` 的 AccessDenied（2 次）與變慢逾時（1 次）都沒有動用。
- plan Task 5 的 4 個核取框全勾。
- controller 在 T5 結案與 T6、T7 備稿時的決定（不是使用者裁示）寫在 plan 變更紀錄「T5 結案與 T6、T7 備稿時的調整」。
- 上一筆文件 `edfeab3` 的同 SHA CI：run 47784359349 attempt 1，12 個 job 全 success（M7 Main 255 秒；程式與 `6ca400d` 相同，那次是 408 秒，差距來自 CI 機器快慢，推論）。
- 本節文件一席審查：C0／I1／M8（M8 SDD `docs-t5/review.md`），都在提交前改完；Important 是三項限制的「已告知使用者」沒有時間紀錄，已在 SDD `STATUS.md` 補記。同席窄審 C0／I1／M1（告知時間寫成還沒發生的時刻、重啟說明），也在提交前改完。

## T2～T4 結案（2026-12-07）

狀態：T2、T3、T4 一起結案，最後一個 code pin 是 `6ca400d`。三片依使用者裁示合併成一次完整回歸，在 T4 的候選上跑，已通過。還沒有任何 production 流程會建立 RecordVersion 3 的列，玩法沒有改變。

| | T2 RecordVersion 3 | T3 複製點、謂詞與封存存取 | T4 預算代理列 |
| --- | --- | --- | --- |
| commit | `b8434aa`、`1379640`、`4f591d6` | `dc177bb`、`bfdefbb`、`6ccc97d` | `02c08f6`（T3 審查 Minor）、`6a03036`、`6ca400d` |
| 新增 JUnit | 25 | 15 | 13（Main 10、Scale 3） |
| mutation | 9 項（plan 5＋追加 4） | 14 項（plan 5＋追加 9） | 14 項（plan 4＋追加 10） |
| 草稿審查（實作前） | 四個角度 C0／I0，Minor 7 件併入 | 三個角度 C0／I0／M2，併入 | 三個角度，Important 1 項（空 ledger 時，收據的中間量測會誤擋已預留的換頁），改程式前修正；Minor 9 項（含 1 項由 Important 降級）併入 |
| 正式審查 | 規格 C0／I0／M1、品質 C0／I0／M5 | 規格 C0／I0／M1、品質 C0／I0／M2 | 規格 C0／I0／M2、品質 C0／I0／M4 |
| focused | 全過，AccessDenied 0 | JUnit 10 類與 M7 七段全過，AccessDenied 0 | JUnit 10 類與 Main、Scale、Corridor 段全過，AccessDenied 0 |
| 同 SHA CI（三次都是 attempt 1，Windows 10 個 job 全 success；Ubuntu 2 個也 success，未採計） | 47748594897（`fdaf90f`） | 47756422855（`6ccc97d`） | 47763118193（`6ca400d`） |

- T2 單獨的完整回歸跑過兩次（HEAD `fdaf90f`，是 `4f591d6` 加 T1 結案文件），都 FAIL，原判與 root 保留：
  - `run-all-5c9ee4420f42490dbf99092fd2d72130`（12:12～12:31）：m5-gametest 60 案 1 失敗 `prepare_seals_a_conflict_when_another_chamber_completed_an_overlapping_projection`；唯一起點是真實 AccessDenied（`quantumchamber_projections.dat` 的原子移動）。依常駐規則換新 nonce 重跑，`4f591d6` 的額度用 1 次。
  - `run-all-ba8b100ce76b46cbbe83d2ea14adf737`（12:31～12:50）：default GameTest 166 案 1 失敗，M2 既有案 `native_experience_orb_crosses_seam_and_returns_before_cleanup_windows` 等換頁超過 30 秒。同案前兩輪約 1400 ticks、8～9 秒建完第二頁，這次 30 秒只推進約 1190 ticks；逐 batch 比對，那一分鐘慢 4.0 倍。推論是本機變慢；拖慢的來源沒有查明。log 中的 AccessDenied 都來自既有案例的刻意注入（12:37 的 M5 H3 受控案、前一案 `m2_final_flush` 的兩則；T1 通過的 root 也有），不是起點。這不符合當時任何重跑規則，所以停下問使用者。
- 使用者裁示（2026-12-07；原文檔 M8 SDD `user-m8-t3-t4-regression-ruling-20261207.md`、`user-m8-slow-rerun-ruling-20261207.md`）：
  1. controller 在主 chat 提議 T3、T4 合併成一次完整回歸（「好處：省約 2 小時 16 分。」「代價：回歸如果失敗，要多花時間分辨是哪一片造成的。兩片各自的審查、指定測試和 CI 照常做。」），使用者原話：「好，T3 和 T4 合併成一次回歸」。
  2. AskUserQuestion（題目與選項由 controller 撰寫）第 1 題：「T2 的完整回歸重跑又失敗了，這次原因不同。166 個測試中有 1 個 M2 的舊測試（經驗球換頁）限時 30 秒，當時電腦突然變慢約 4 倍，所以逾時。同一份程式上一輪這個測試是通過的，T2 也沒有改到它用的程式；是什麼拖慢電腦還沒查出來。現有規則只准 AccessDenied 和熔岩自動重跑，這種情況要問你。T2 的回歸要怎麼補？」使用者選「併入 T3、T4 那次（建議）」。選項說明：「T2、T3、T4 合併成一次完整回歸，在 T4 做完的版本上跑，現在直接開始 T3。省約 2 小時 16 分。T2 先以指定測試、兩席審查和 CI 的 Windows 各 job 通過為準，回歸通過後三片一起結案。代價：回歸若失敗，要多花時間分辨是哪一片造成的。」未選：「現在單獨重跑 T2」。
  3. 同一次呼叫第 2 題（常駐規則）：「之後的完整回歸如果又因為電腦變慢而讓限時測試逾時，要不要也訂成固定規則，不用每次問你？」使用者選「每個版本可重跑 1 次（建議）」。選項說明：「條件：失敗的只有限時逾時，log 能證明伺服器當時跑得明顯比通過的那輪慢，而且失敗的測試不經過這一片改的程式。保留失敗紀錄，換新 root 重跑 1 次，額度和 AccessDenied 分開算。同一版本第 2 次，或有一項條件不符，就停下問你。」未選：「每次都問我」。
- controller 的讀法（不是使用者裁示）：合併只適用 T2～T4，其他 task 仍每片一次；變慢逾時規則的讀法見 AGENTS「M8 完整回歸變慢逾時的單次重跑規則」。
- controller 在這三片的決定寫在 plan 變更紀錄「T2～T4 期間的調整」。待使用者知悉的有兩件：T4 的封存判斷採較嚴的讀法；4096 筆全是新宇宙的走廊本來就寫不進存檔，最多約 3945 筆（journal 裡只有這一列時）；碰到 16 MiB 之後，後面的門不出現、旅程照常（spec 7.4、D-20；4096 筆的上限是 D-27）。
- 合併的完整回歸：`run-all-f84c589fefc743a6b728e62bc50c5a61`（14:21:14～16:51:03，2 時 30 分，沒有跨午夜）自然 `END ALL exit=0 HEAD=6ca400d…`；`summary.json` SHA-256 `12DA3B8498ADF700809E0BB2F188E0CA8D14E70C476835E9D04C455880CDF3F7`；`m7native=COMPLETE:65`、`m7game` 七段案數與 T1 相同、`m7scale=PASS:14`、`m6=35/35`、`junit=1300`。`m8-accept-check` 正例 `ACCEPT_FAILS=0`；舊值負控 `ACCEPT_FAILS=4`、exit 1。第一次就通過，沒有動用任何重跑額度。
- 耗時（T4 S5）：`growthComputationUnderHundredMillis` 的中位數本機 14.9 ms，CI Scale 段 21.8 ms，CI windows-native 18.8 與 25.8 ms；上限 100 ms，plan 的風險線 50 ms。
- M7 各段的 CI 秒數（約 450 秒回報線）：Main 段在 T3 是 396 秒、T4 是 408 秒（91%）。T5 的 Step 0 會把 T4 的四段長測試移到 Scale 段，降低 Main（controller 的決定）。
- 額度：`4f591d6` 的 AccessDenied 用 1 次、剩 1 次；`6ca400d` 的 AccessDenied（2 次）與變慢逾時（1 次）都沒有動用。
- plan 核取框：Task 2 勾 7 個（S4 不勾）；Task 3 勾 5 個（S2 不勾）；兩者都是做法和寫法有差異，行末註明；Task 4 的 7 個全勾。
- 本節文件一席審查 C0／I1／M10（M8 SDD `docs-t2t4/review.md`），都在提交前改完；Important 是 plan Task 2 的 S4 誤勾。同席窄審 C0／I0／M1，同輪修。

## T1 結案（2026-12-07）

狀態：T1（D-4 目的端共用元件純搬移）結案，code pin `b33dc3b0f712d29c33475f7c8aaf1019f25b76e9`；push 後 `ls-remote` 讀回 feature `b33dc3b`、main `acec10f`。T2 已開始；使用者同日指示「回歸過了直接進 T2」「T2 好了直接接 T3」。

- 內容：`db497d9..b33dc3b` 三筆。新增 `CollapseTarget`、`DestinationPreparer`、`UniverseCrossing`，`CollapseService`、`DestinationResolver`、`PassageService` 改為呼叫它們；新增 `scripts/verification/m8-accept-check.ps1`。不改行為：既有 JUnit、testmod、mixin 與 T4 檔都沒有變動，原有 log 字句一個不少。
- 測試：RED 是 `CollapseTargetTest` 的編譯失敗（只缺 `CollapseTarget`）；plan 列的 4 個 mutation 都被指定的案殺掉並逐位元還原；focused 全過，其中 HomeDoor 段重跑過一次（見「額度」）。
- 審查：規格席 ✅ C0／I0／M1，品質席 Approved C0／I0／M5（兩席的一項 Minor 相同）。Minor 併入 T2 的 Step 0 與 T10，plan 已補記。
- 本機完整回歸：`run-all-98327a332e874586ace55cffe2a06c31`（09:36:33～11:52:51，2 時 16 分，沒有跨午夜）自然 `END ALL exit=0 HEAD=b33dc3b…`；`summary.json` SHA-256 `68AF7DCF99913CCDCCB29678F1E0D067EB0A76F2FE9DA5D1DA5C739A2751E71D`；`m7native=COMPLETE:65`、`m7game=Main:36,Corridor:37,Select:28,Passage:18,HomeDoor:23,Entry:15,EntryTrip:6`、`m6=35/35`、`junit=1247`（M7 結案 1245＋2）。`m8-accept-check` 正例 `ACCEPT_FAILS=0`；舊值負控 `ACCEPT_FAILS=4`、exit 1。
- 同 SHA CI：run 47730230187 attempt 1，Windows 10 個 job 全 success（default GameTest 1436 秒；M7 Main 244、Corridor 207、Select 197、Passage 161、HomeDoor 289、Entry 141、EntryTrip 98、Scale 146 秒）。Ubuntu 未採計：`m7-validation` success；`build` failure（M5 GameTest `sealed_door_with_a_membrane_keeps_its_pending_close_when_a_player_uses_it`，其後兩個 M6 step 也失敗）；同案在 `db497d9` 的 Ubuntu 與 `b33dc3b` 的 Windows 都通過，依 Windows 優先驗證不調查。
- 額度：`b33dc3b` 的 AccessDenied 用 1 次、剩 1 次。HomeDoor 第一次 23 案中 21 案失敗，起點是唯一一次真實 AccessDenied（`HomePassage.commit` 寫 `quantumchamber_sessions.dat` 時原子移動被拒，不經過搬移的程式），其餘 20 案是連坐；其中 3 案由留下的列的座標推得，17 案的 log 有「HOME 入場前置不符」。原 root `m8-t1-f-b33dc3b0/homedoor` 保留原判，換新 root 重跑 23／23 通過。熔岩與 CI 單一 job 重跑都沒有動用。
- plan Task 1 的 10 個核取框勾 9 個；S4 的做法和寫法有差異，不勾並在行末註明。
- 上一筆文件 `db497d9` 的同 SHA CI 47724909115 attempt 1，12 個 job 全 success。
- controller 在 T1 結案與 T2 備稿時的決定（不是使用者裁示）寫在 plan 變更紀錄「T1 結案與 T2 備稿時的調整」。
- 本節文件一席審查 C0／I0／M6（M8 SDD `docs-t1/review.md`），Minor 同輪修。

## plan 採用與使用者裁示（2026-12-07）

狀態：implementation plan [`docs/superpowers/plans/2026-12-06-m8-continuous-travel.md`](../superpowers/plans/2026-12-06-m8-continuous-travel.md) 已採用（T1～T15）；plan 第 7 節 Q1～Q5 與 Step0 CI 的「環境證據」讀法，使用者都已裁示（六題都選建議項）。spec 文末的勘誤節依第 5 題生效。（當時）production 尚未改動，下一步是 T1。

- plan 審查（審查報告都在 M8 SDD）：
  - 規格席：初審 C0／I3／M7 → 窄審 C0／I1／M2；
  - 技術席：初審 C0／I3／M9 → 窄審 C0／I1／M4 → 第二次窄審 C0／I0／M1。兩席第一次窄審的 Important 是同一項（T12 驗 V09 的故障注入選錯種類），由技術席一席做第二次窄審；最後一項 Minor 由 controller 同輪修正。
  - plan 審查期間 controller 的主要決定（不是使用者裁示；完整清單見 plan 檔頭變更紀錄與 M8 SDD `plan-fix1-report.md`、`plan-fix2-report.md`）：A 已拆除時點 HOME 門的提示修正放在 `SuperpositionSessionManager`，不改 T4 檔 `HomeRootTickets`；T12 改用既有的 flush 探針（`FLUSH_PROBE`）驗 V09 (a)；T9 的 production commit 與建段 CI commit 一起 push，結案採計建段 commit 的同 SHA CI。
- 使用者裁示（2026-12-07，AskUserQuestion 兩次呼叫共 6 題，題目與選項由 controller 撰寫；原文另存 M8 SDD `user-m8-plan-ruling-20261207.md`，SHA-256 `E77C9DDE0D34153E34E15CD853DBD330441AE1806B375F57BF776711082F2543`）。下面照錄題目、使用者選的選項標籤與選項說明，以及未選的選項：
  1. T4 檔（plan Q1）。題目：「M8 要修改兩個 M7 的「T4 檔」（M7 回程收尾的核心檔，依常駐規則改之前要問你）：遊戲程式 `HomeClosure.java`（T9：讓經一般門前往下一個宇宙的旅程，也走 M7 已驗過的收尾流程：改當站門、存檔、留收據、解除佔用），以及測試程式 `M7HomeClosurePhases.java`（T13、T14：在原生列清單各加一行，接上 M8 的 19 個原生列）。其他 T4 檔（`HomeRootFence`、`HomeRootTickets` 等）不改；實作中若發現必須改，改前另問。同意嗎？」使用者選「同意兩檔（建議）」。選項說明：「一般門旅程沿用 M7 已驗過的收尾流程，改動集中在既有的判斷點；原生列清單維持單一來源。」未選：「只同意 HomeClosure」「都不同意」。
  2. CI 段（plan Q2）。題目：「M8 新增約 66 個 Windows GameTest。全部放進 M7 既有的 GameTest 段，會讓多段超過約 450 秒的回報線；依常駐規則，加段要問你。要加幾段？（秒數是用 M7 結案 CI 的實測反推；每段在它的第一個測試類別出現時才建，分在 T7、T9、T10 三次建。）」使用者選「加三段（建議）」。選項說明：「出發類 9 案併入既有的 Entry 段；新段 ExploreSelect（選門 22 案）、ExploreDoor（門與終局 15 案＋ SOURCE 6 案）、ExploreTrip（旅程與封存 14 案）。估計各段 247～291 秒，慢 runner 約 323～381 秒，極慢時最高約 427 秒。CI 的 Windows 驗證 job 由約 34 分增到約 52 分（上限 90 分）。」未選：「加四段」「加兩段」。
  3. 原生分片（plan Q3）。題目：「M8 新增 19 個跨 JVM 原生列（總數 65 → 84）。SelfTest 負控估最多約 924 個、約 15 秒，都在你訂的每次 1000 個／120 秒內，不需要放寬。這 19 列在 CI 要怎麼跑？」使用者選「併入既有分片（建議）」。選項說明：「不新增 CI job：11 列併入 corridor 片、8 列併入 restart-receipt 片。兩片各估約 24～25 分鐘，最壞約 43～45 分鐘，低於單步 60 分鐘的上限；整個 CI 約晚 4 分鐘完成。」未選：「新增兩片」「新增一片」。
  4. 既有測試（plan Q4）。題目：「你第 9 題選「不檢查，點 HOME 才查」，取消了從投影出發時的原艙檢查，所以 M7 有些測試要移除或改寫（範圍以 grep 全面盤點）：移除 3 案，它們測的就是已取消的出發檢查，其他斷言由 M8 新案接手；另有幾案移除「出發檢查」的子情境，其餘斷言保留；其他只改讀法，或改成等出發寫入完成，斷言保留；「原艙被拆除」的子情境依你第 7 題改成「不能出發」。原生列數不變。同意嗎？」使用者選「同意（建議）」。選項說明：「被移除的都是你裁示取消的行為，其他斷言都有新案接手或保留；實作中若發現必須減少原生列，先問你。」未選：「保留成反向斷言」。
  5. spec 勘誤（plan Q5）。題目：「plan 審查發現，已採用的 spec 第 13 節有兩處要勘誤。依規則，改 spec 要先問你，同意前不生效。E-1：第 13 節寫「原艙斷電／停用／拆除／結構不完整時都出發成功」，但其中「拆除」依你第 7 題（A 被拆除後，這座艙所有投影都不能再出發），應該是「不能出發、提示原艙已拆除」。E-2：第 13 節漏列了 10 處依賴「出發時原艙檢查」的既有案例，勘誤逐案寫明怎麼改、保留哪些斷言，範圍與上一次問你的「既有測試」那題相同。勘誤只加在 spec 文末，不動本文。同意嗎？」使用者選「同意這節勘誤（建議）」。選項說明：「spec 與你第 7、9 題一致，測試改寫的範圍也完整寫進 spec。」未選：「只同意 E-1」「都不同意」。
  6. 重跑規則（本檔「Step0 的同 SHA CI」節的待使用者確認）。題目：「Step0 文件 commit 的 CI 有一個 Windows job 失敗：GameTest 卡在原版的區塊生成。隨機地形剛好生出 Allay，原版載入它時同步等待鄰近區塊。我依「CI 單一 job 有環境證據可重跑一次（每個 commit 一次）」重跑，重跑後全綠。但規則要求「有證據指向環境」：我的理由是只改文件、程式和已通過的 acec10f 相同、卡在原版程式，這證明的是「不是這次改動造成」，不是 CI 機器的問題；M7 的兩次前例，證據都指向機器。另外，卡住的堆疊裡有 testmod 控制 tick 節奏的 paceTick，我沒有驗證它無關。這類情況算不算環境證據？」使用者選「算，可以重跑（建議）」。選項說明：「這次重跑記為合規。以後同類情況（程式與已通過的 commit 相同，卡在原版程式或隨機內容）也可以用掉該 commit 的一次重跑；第二次，或追不到原因，仍然停下。」未選：「不算，要停下問我」。
  - 第 1～3 題是一次性授權，只限 plan 列出的範圍（controller 的讀法）。第 6 題擴充了常駐規則「CI 單一 job 偶發失敗重跑一次」（AGENTS 該段已同步）。
- spec 採用 commit `efef17c` 的同 SHA CI：run `47676899652` attempt 1 completed／success，12 個 job 全 success。

## binding spec v1.5 採用（2026-12-07）

狀態：binding spec [`docs/superpowers/specs/2026-12-06-m8-continuous-travel-design.md`](../superpowers/specs/2026-12-06-m8-continuous-travel-design.md) v1.5 已採用（SHA-256 `EBEE8EC7438C6A2E27F046D43167022456095D168F8FEEC257D859417E9B3E4F`，892 行）。plan 尚未起草，production 尚未改動。

- 起草前：唯讀盤點（M8 SDD `inventory-m8-20261206.md`）列出三個玩法問題，使用者 2026-12-06 作答，見下方「玩法補充裁示」第 7～10 題。
- 審查（審查報告都在 M8 SDD，gitignored）：
  - 規格席：初審 C0／I4／M13 → 窄審 C0／I0／M4（Minor 同輪修）。
  - 技術席：初審 C0／I5／M11 → 窄審五輪，Important 依序 2、1、1、1、0；最後一輪 C0／I0／M2，由 controller 同輪修正。前一輪的 Important 都已關閉（其中第一次窄審有三項只到 PARTIAL，在第二次窄審才關閉）；各輪新抓到的 Important 有封存原因的讀取點、寫出結果不明時的語意、閘門含權威（技術席自己標為 v1.1 起就有、前兩輪漏看）、重啟限定封存的死路。
  - 兩席都沒有提出必須改成使用者裁示的玩法題；起草者也沒有新的待使用者裁示。
- controller 在審查期間的主要決定（不是使用者裁示；都標 [D]。這裡只列玩家或管理員較可能注意到的，完整清單見 spec 第 16 節「待使用者知悉」與 [D] 表）：
  - 某站的新宇宙候選無法產生、候選寫入失敗或超過容量時，該批門不出現、之後重試，旅程不失敗，HOME 門照常（D-20、D-27）。依據分開寫：持續性的來源失敗依 M7 範圍裁示第 14 題細節 c；暫時性寫入失敗與容量上限是為了與 HOME 選定一致、不把人彈回（spec 第 16 節第 4 點）；
  - 一般門的選門寫入失敗時，比照 M7 HOME 門：留在走廊、提示可以再點（D-21）；
  - 選了一般門之後只保留被選中的那一筆候選紀錄，在 M8 的新列取代 M4 的 append-only 契約（候選只增不刪，M4 spec §8；D-3）；
  - SOURCE（直接開門、留在當站）的收尾次序是改門 → checkpoint → 移除，有退避，重做與重啟重試不要求參與者在艙內、不要求供電（D-5、D-31）；當站權威持續失效時 SOURCE 也封存，可走 M7 v1.6 D 的解除路徑（D-32）；
  - 閘門只看已載入、結構、供電，權威在閘門之後核對（D-32）；重啟限定封存的重試在權威持續失效時也會轉成永久封存（D-33）；
  - 曾 READY 的一般門列在當站權威持續失效時會一直 BUSY，與 M7 HOME 列相同，列為已知限制（這一點在 spec 第 14 節，不在第 16 節）。
- spec 第 17 節依常駐規則⑥留到 plan 階段才問使用者的四項：修改 M7 T4 檔 `HomeClosure.java`；M8 GameTest 是否加 CI 段；原生列與 SelfTest 的上限、CI job 或分片；既有原生列若必須減少。

## Step0（2026-12-06，只改文件）

狀態（當時）：M8 範圍已和使用者確認（六題都選建議項，見「範圍裁示（2026-12-06）」節）；工作樹與分支已開出；本筆補記 M7 結案的兩項事後裁示與 6 檔備份的刪除，更新 AGENTS 入口與「正確工作區」。

### 基線

- 分支 `codex/m8-continuous-travel`，工作樹 `.worktrees/m8-continuous-travel`，2026-12-06 從 main `acec10fed3ed2f2d963e000d5cae0efa381f011f` 開出（`git worktree add -b`）。
- 開工前在主 checkout 唯讀核對（2026-12-06）：
  - 主 checkout 在 `main`，HEAD＝`main`＝`origin/main`＝`acec10f`，`git status` 乾淨；
  - annotated tag `m7`：object `33fc7c682b1ee661dd8a3b44e75604fbfa1e8d28`，peeled `f2b2c1c9781947b311a93ecb70e2e5206278971d`；
  - `git ls-remote`：`refs/heads/main` 與 `refs/heads/codex/m7-return-home` 都是 `acec10f`，tag 與本機相同；
  - `git worktree list`：主 checkout（`acec10f`）與 `.worktrees/m6-w10-m5-producer`（`a2d2b40`，detached）。
- `acec10f` 的 CI（以 `gh run list`／`gh run view` 讀回）：
  - run `47493653483`（`codex/m7-return-home` 的 push，attempt 1）completed／success，12 個 job 全 success（Windows 10 個、Ubuntu 2 個）；
  - run `47496572421`（main 的 push，attempt 1）completed／success。
- `.worktrees/m6-w10-m5-producer` 是完整回歸 W10 preflight 用的 producer，保留，本筆沒有動。
- 本 Step0 只改文件，沒有跑 Gradle 或任何 gate。

### M7 結案的兩項事後裁示（2026-12-05）

來源：使用者 2026-12-06 貼入本對話的接手提示詞（由前一個 controller 對話起草）。以下照錄題目、使用者選的選項標籤與選項說明；提示詞該節的標題寫明「（2026-12-05，AskUserQuestion）」，題目與選項由前一個 controller 撰寫。

1. 單一 job 重跑規則的「pin」。
   - 題目：「M7 結案文件 acec10f 已 push（CI 47493653483 跑中）。有一件事要請你事後確認：12-04 T8 文件 f2b2c1c 的 CI 有一個 job 偶發失敗，我沒問你就照「單一 job 重跑一次」規則重跑了，重跑後全綠，之後才快轉 main、打 tag m7。規則原文是「之後的 pin 若再遇到有證據指向環境的單一 job 失敗，同樣允許重跑該 job 一次」，但 f2b2c1c 只改文件、程式和 c1bcd9b 一樣，而 c1bcd9b 的那一次已經用掉。這裡的「pin」怎麼算？」
   - 使用者選：「每個 commit 各一次（建議）」。
   - 選項說明：「只改文件的 commit 也有自己的一次。這次重跑算合規，plan 的 :424、:426 維持勾選，文件裡的「待確認」改成你的裁示。理由：這條規則原本就是為了避免偶發失敗逼著一直換版；若只改文件的 commit 不能重跑，就得再推一筆文件才能拿到新 CI。」
   - 未選：「每個程式版本一次」。
   - 本筆的落實：CI 47320260196（`f2b2c1c`）的重跑合規；M7 plan :424、:426 維持勾選；M7 note、AGENTS、M7 plan 檔尾的「待使用者確認」改成已裁示。單一 job 重跑規則自此以 commit 計：每個 commit 一次（含只改文件的 commit）。
2. main 是否前進到 `acec10f`。
   - 題目：「結案文件 acec10f 只在 feature 分支，main 還停在 f2b2c1c，所以 main 上的 AGENTS 入口仍寫著「之後由使用者決定 main、tag、worktree 退役」。要不要把 main 也前進到 acec10f？」
   - 使用者選：「CI 綠後快轉到 acec10f（建議）」。
   - 選項說明：「等 acec10f 的 CI 全綠後，在主 checkout 執行 git merge --ff-only 到 acec10f，然後 push main 並讀回確認。tag m7 維持指向 f2b2c1c、不移動。這樣下一個 milestone 從 main 開出時，讀到的就是最新入口。」
   - 未選：「main 維持 f2b2c1c」。
   - 執行（接手提示詞的紀錄）：CI 47493653483 attempt 1 的 12 個 job 全 success（Windows 10/10）之後，main 以 `--ff-only` 前進到 `acec10f` 並 push，遠端讀回 main 與 feature 都是 `acec10f`，tag `m7` 不動。本對話開工時的唯讀核對（見「基線」）與此相符。
   - 這是一次性授權，已用掉；不外推為其他 main 前進的授權（controller 的讀法，比照 M5～M7 專屬裁示）。

### 6 檔備份資料夾的刪除（2026-12-06）

- 主 checkout 原本的 6 份未追蹤 docs 檔，M7 合併前移到 repo 外 `C:\Users\Ben\Documents\QC-main-untracked-backup-20261205\`，M7 文件寫「備份保留到使用者說可以刪」。
- 依前一個 controller 對話的紀錄（controller 的記憶，不是 tracked 文件；本對話沒有看到原話）：使用者 2026-12-06 指示「刪除6 份檔的備份資料夾避免佔用儲存空間到處有垃圾」；刪除前以 `git hash-object --no-filters` 核對 6 檔與 main `acec10f` 的 blob 全部相同，之後刪除（約 11 MB）。
- 本對話開工時核對：該路徑不存在。6 檔的內容由 main `acec10f` 的 tracked 版本保存（「納入 git 的使用者檔案」節，見 M7 note）。
- M7 人工 smoke 證據 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-04-m7\` 仍在（只讀）。

### Step0 的文件變更

- 新增本檔。
- AGENTS：「正確工作區」加 M8 工作樹；「目前接手入口」加 M8 段，12-05 段標為歷史，段首加補記，段內「待使用者確認」改成已裁示，備份刪除與 main 前進也補記；「Git 邊界與分支策略」的「M7 整合與工作樹退役專屬裁示」main 那一點補記備份已刪，其後新增「M7 結案事後裁示（2026-12-05）」照錄原文；「M7 CI 單一 job 偶發失敗重跑一次」段改成已裁示並註明沿用到 M8。
- M7 note「最新：M7 整合與工作樹退役（2026-12-05）」節與檔頭摘要：「待使用者確認」改成已裁示；備份刪除（三處）與 main 前進（兩處）補記。
- M7 plan :424、:426 行末與檔尾「2026-12-05：M7 整合（controller）」小節：「待使用者確認」改成已裁示。

### Step0 審查

- 一席文件審查：C0／I5／M8。5 項 Important 都是引號、對應或補記的缺口（轉述加了引號、Minor 處理的兩種說法互相矛盾、「T4 檔」的對應擅自加了例外、流程節沒有出處、M7 note 兩處漏補記），沒有不實事實；照錄的原文逐字相符，SHA、run id、tag 與備份資料夾狀態都以唯讀指令核過。
- fix1 後同席窄審：I-1～I-5 全部關閉，M-1～M-8 全部關閉（M-5 接受說明：提示詞該節標題寫明 AskUserQuestion）；另查出 4 項 Minor（T4 testmod 清單漏列、排除共用檔的依據只說一半、AGENTS 與本檔的收斂條文對應不完全一致、執行節奏一條的歸屬），依執行節奏在同輪修正，不再送複審。

### Step0 的同 SHA CI

- Step0 commit `45610360ca17a4a88e4c7c8f6c0dd5cfa064fcf8`（只改文件）已正常 push，`ls-remote` 讀回相同；main 仍是 `acec10f`。
- run `47662929796`（push，`codex/m8-continuous-travel`）attempt 1 completed／failure：唯一失敗的 job 是 `m7-validation (windows-latest, Windows)`，step 16「執行 M7 Entry 段 GameTest」以 `M6_PHASE_DEADLINE_EXCEEDED reason=idle` 中止（超過 90 秒沒有輸出），step 17、22 因此沒有 `summary.json` 而連帶失敗；其餘 11 個 job success。原判保留。
  - 卡在 Entry 段既有案 `select_check_messages_follow_root_status_and_building_hint`，最後一行測試案例 log 是 15:13:21 的 `select_messages/INVALID_STRUCTURE/released`；之後只有 GameTest 進度列（`[+++++++++++_   ]`，11 案完成、1 案執行中）。
  - 自動留下的兩份執行緒快照相隔 10 秒，Server thread 的 CPU 時間都是 23437.50 ms：停在原版區塊生成載入實體 → `AllayEntity.updateEventHandler` → `World.getChunk` 同步等待；堆疊中唯一屬於本專案的 frame 是 testmod 控制 tick 節奏的 `paceTick`（主迴圈的包裝）。
  - 原件（失敗 step 的 log 與 Entry 段 artifact）存在 M8 SDD `ci-47662929796-4561036-attempt1/`（`failed.log` SHA-256 `C0987A2818B7039CFD752A45958029FB496FDEB28C6DC8D3D584F295A842B6DC`、`entry.zip` SHA-256 `B2845DC89B814327D7140A9291511C9743A2A478BC45875DE97D94B388371084`）。
- controller 的判斷（不是使用者裁示）：這筆只改文件，程式與 `acec10f` 相同，`acec10f` 的同一個 job（CI 47493653483）success；卡住點在原版 worldgen，M6 起每個宇宙的地形是隨機的，這次剛好生成到有 Allay 的結構。依「CI 單一 job 偶發失敗重跑一次」與 2026-12-05「每個 commit 各一次（建議）」，用掉 `4561036` 的一次：以 `gh run rerun 47662929796 --failed` 只重跑該 job。
  - 已裁示（2026-12-07）：使用者選「算，可以重跑（建議）」，這次重跑記為合規，原文見「plan 採用與使用者裁示（2026-12-07）」節第 6 題。以下是裁示前的紀錄。
  - 待使用者確認（當時）：規則原文是「之後的 pin 若再遇到有證據指向環境的單一 job 失敗，同樣允許重跑該 job 一次；第二次或追不到環境證據就停下」（AGENTS「M7 CI 單一 job 偶發失敗重跑一次」段）。上面三點證明的是「不是這次改動造成」，不是 CI 機器本身的環境因素；M7 的兩次前例，證據都指向機器（推測非 NTFS、CI 機器慢）。把「非本次改動造成、由隨機地形觸發的原版卡住」算成環境證據，是 controller 的讀法，不是使用者裁示；2026-12-07 01:0x 已在主對話的回覆中告知使用者並請確認（M8 SDD `STATUS.md` 同時段條目），使用者尚未回覆，這題也會併入 plan 審查後的那批問題。另外，堆疊中的 testmod `paceTick` 在 `runTasksTillTickEnd` 結尾再呼叫一次 `runTasks`，卡住的任務就是從這裡執行；它和原版的主迴圈行為相近，但「這次卡住與 `paceTick` 無關」沒有驗證過。若使用者不採這個讀法，這次重跑記為違反規則的一次，原判與 attempt 2 的結果照實保留，不回退。
- attempt 2 completed／success：12 個 job 全 success（Windows 10 個採計；Ubuntu 的 `build`、`m7-validation (ubuntu-latest, Ubuntu)` success，未採計）。

## 範圍裁示（2026-12-06）

使用者以 AskUserQuestion 分兩次作答，六題都選建議項。題目與選項由本對話的 controller 撰寫；下面照錄題目、使用者選的選項標籤與選項說明，以及未選的選項。原文另存 M8 SDD `user-m8-scope-ruling-20261206.md`（gitignored，SHA-256 `3D4D4F03ECB38EE75FA449A8B0CC705A7E0FD6D3B26751BB0488DDAE3EF3ABF5`）。

### 1. M8 範圍

- 題目：「M8 要做哪些？「連續穿越」指：B（及之後各站）的投影艙走廊，除了 M7 的 HOME 門，再加回一般候選門，規則照 11-13 第 15 題「一律以 B 為準」：原艙門直接打開＝留在 B；同 seed 新宇宙以 B 的生成設定為基準；已去過的宇宙排除 B 與 A；走廊中途取消或藥效到期回 B。A 不能回時只鎖 HOME 門、一般門照常（M7 細節 a 已定）。另有 11-18 列為「放 M8」的四項：停用與拆除權限（現在任何玩家都能停用別人的原艙）、離線參與者（有人中途離線，收尾要等他重新上線）、原地重建艙（同位置重建可能抽到舊艙去過的宇宙而再次封存）、等待上限與狀態提示（例如目的地準備階段沒有等待上限、也沒有提示）。第 15 題的規則若要改，請用 Other 說明。」
- 使用者選：「只做連續穿越（建議）」。
- 選項說明：「M8 只做上述連續穿越，第 15 題四條規則照原樣；四項延後項目另開下一個 milestone。範圍小、較快合併 main 試玩；我判斷四項不依賴連續穿越，分開做不會重工。」
- 未選：「連續穿越＋四項」（說明：「同一個 milestone 一起做完才合併。少開一個 milestone，但 M8 會比 M7 更大，合併與試玩都較晚。」）；「連續穿越＋等待與提示」（說明：「只加「等待上限與狀態提示」：多站之後狀態更多，玩家較需要提示。其他三項延後到下一個 milestone。」）。

### 2. 往下走

- 題目：「到了 C 之後，C 的投影艙能不能再出發到 D、E…（一直往下走）？」
- 使用者選：「可以一直往下（建議）」。
- 選項說明：「每一站的投影艙都以自己所在的宇宙為準：從 C 出發時，同 seed 以 C 的生成設定為基準，已去過的宇宙排除 C 與 A（B 可以是候選）。規則和從 B 出發完全相同，不用另外計站數。」
- 未選：「只到 C 為止」（說明：「從 B 可以到 C，但 C 的投影艙只能走 HOME 門回家、沒有一般門。要另外記「這是第幾站」，多一條規則與對應測試。」）。

### 3. C 的回家門

- 題目：「在 C（或更後面的站）點 HOME 門，要回到哪裡？」
- 使用者選：「回原艙 A（建議）」。
- 選項說明：「沿用 M7：A 永遠是家，任何宇宙裡由這座艙產生的投影艙都能回家，落點是 A 原艙同座標；HOME 門鎖住的條件（A 供電、啟用、結構完整）也照 M7。想回 B 只能靠一般門剛好抽到 B 這個「已去過的宇宙」。」
- 未選：「回上一站」（說明：「C 的 HOME 門回 B，B 再回 A，一站一站退回。要記錄整條路線，回到 B 時還要確認 B 的艙仍可用；改動較大，也和 M7「A 是家」的說法不同。」）。

### 4. 切分

- 題目：「M8 要一次做完再合併 main，還是拆成多次合併？（若第 1 題納入延後項目，也一併決定先後）」
- 使用者選：「一次做完，穿越優先（建議）」。
- 選項說明：「連續穿越整套做完、驗收後才合併 main、打 tag；若納入延後項目，排在連續穿越之後、同一次合併。內部 task 由我寫進 plan 並經審查。理由：每次合併都要一輪完整回歸、同 SHA CI、人工 smoke 與整分支審查，次數越少總成本越低。」
- 未選：「分次合併」（說明：「先做「B 走一般門到 C」並合併試玩，其餘部分各自再合併。較早能玩，但每次合併都多一輪完整回歸、CI、人工 smoke 與審查。」）；「延後項目優先」（說明：「若第 1 題納入延後項目，先做延後項目，再做連續穿越，最後一次合併。」）。
- 第 1 題沒有納入延後項目，所以本題只決定「一次做完再合併」。「合併 main、打 tag」是完成目標；實際的 main 合併與 tag 仍各自另問（AGENTS「Git 邊界與分支策略」，controller 的讀法）。

### 5. 常駐規則

- 題目：「M7 的常駐規則要不要沿用到 M8？①只以 Windows 驗證（Ubuntu CI 照跑不擋、不修 Linux 問題、不加 Ubuntu 專屬測試）；② AccessDenied（含追得到的連坐）每個 code pin 可換新 nonce 自動重跑 2 次；③ M5 熔岩偶發：CI 同簽章不擋，本機完整回歸每個 code pin 可重跑 1 次；④ CI 單一 job 有環境證據可重跑一次（每個 commit 一次）；⑤ M7 收斂與節奏：完成定義只四件事（正常操作可玩、完整回歸＋同 SHA CI、人工 smoke、合併＋tag）、每片 1 實作＋規格品質 2 席並行、fix round 由提出的那席窄審、Minor 只進技術債表、權限內自己決定不問；⑥改 spec、縮小驗收、放寬時限、加 CI 段仍要問你。另外「完整回歸不得跨本機午夜」是我的執行規則，腳本修好前照做。」
- 使用者選：「全部沿用（建議）」。
- 選項說明：「①～⑥照 M7 原文沿用到 M8；M7 專屬的字眼（例如 GameTest 段名、T4 檔）由我在 Step0 寫明 M8 的對應。」
- 未選：「沿用，但加 CI 段免問」（說明：「①～⑤沿用；⑥的「加 CI 段」改成我自行加段、事後回報（改 spec、縮小驗收、放寬時限仍要問）。M7 期間每次加段都停下問過你。」）；「只沿用①～④」（說明：「驗證與偶發處理沿用；⑤收斂裁示不沿用，到 M8 後段視情況再定。⑥是既有底線，照舊。」）。
- M8 的對應見下方「沿用 M7 的常駐規則」節。

### 6. 人工 smoke

- 題目：「M8 收尾的人工 smoke（實際開遊戲試玩連續穿越）由誰操作？」
- 使用者選：「由 Claude 代操作（建議）」。
- 選項說明：「比照 M7：自動操作測試世界並截圖留證，結果寫進驗收清單；開始前仍會再問你一次。」
- 未選：「我自己操作」（說明：「由你照清單操作並回報結果，我整理成驗收紀錄。」）；「收尾時再決定」（說明：「現在不定，M8 收尾時再問。」）。
- 這是操作方式的決定，不是現在就授權代操作；開始前仍要另問。

## 玩法補充裁示（2026-12-06，spec 前盤點之後）

Step0 之後的唯讀盤點（M8 SDD `inventory-m8-20261206.md`，SHA-256 `144567835578C4BB632DF7871CCAB7F46D791A0B5B776AE8C66E05B3B0E01FDA`）列出三個現有裁示推不出的玩法問題；controller 抽查程式後（例如第 1 題：`HomeEndpointAuthority.resolveEntry` 要求 A 的 registry 紀錄存在且未拆除，`HomeEndpointAuthority.java:22-26、:112-117`）改寫成選項題，另加第 4 題確認「已去過的宇宙」的範圍。使用者以 AskUserQuestion 一次作答，四題都選建議項；題目與選項由 controller 撰寫。原文另存 M8 SDD `user-m8-gameplay-ruling-20261206.md`（SHA-256 `FB7CD4FEB7436A3EBFBBD7DDFF46BC74341687C6C922E80BB9A0870793015747`）。

### 7. A 被拆除

- 題目：「原艙 A 被拆除（不是斷電或停用）之後，B、C 等投影艙還能不能走一般門繼續旅行？兩份依據互相衝突：M7 細節 a 寫「原艙不在或沒電……到第二個 milestone 走廊有其他門時，改成只鎖回家門」；但設計稿不變量 18 與 M5 規格寫「原艙拆除後，投影變成不會啟動的 Dead Chamber」，M7 現行程式也是 A 拆除後 B 認不出原艙（比較器 0）、不能出發。A 斷電、停用、結構不完整時只鎖 HOME 門、一般門照常，這點不變。」
- 使用者選：「變 Dead Chamber（建議）」。
- 選項說明：「A 被拆除後，這座艙所有投影都不能再出發（沿設計稿「A 是錨」與 M7 現行行為，改動最小）；細節 a 的「原艙不在」改讀為不適用。拆除當下已在進行的一般門旅程照常走完（目的地不是 A）；已選 HOME 門的照 M7：停止回程。」
- 未選：「只鎖 HOME 門」（說明：「照細節 a 字面：A 拆除也只鎖 HOME 門，投影艙繼續當出發點。代價：投影要能在沒有 A 的情況下確認身分（改動較大）；M7 的永久封存解除要靠 A，A 不在之後投影一旦封存就沒有出口。」）；「Dead，進行中也停」（說明：「同第一項，但拆除當下進行中的一般門旅程也立刻停止，全員回到出發的投影艙。規則一致，但多一個「旅程中監看 A」的機制。」）。

### 8. 同時點門

- 題目：「在 B 的走廊裡，有人點了 HOME 門、系統正在暫時載入 A 檢查（M7 最多約 10 秒，提示「正在檢查原艙…」）時，隊友點了一般門，要怎麼辦？M7 的走廊只有 HOME 門，沒有這個問題；M8 有一般門後才會發生。」
- 使用者選：「先點的人贏（建議）」。
- 選項說明：「點 HOME 門就先占住這次選擇；檢查期間其他人點一般門只會看到「已有人在選回家門」。A 檢查失敗（HOME 門鎖住）就放開，大家可以再選。符合直覺，只多一個最多約 10 秒的暫時狀態。」
- 未選：「先鎖定的贏」（說明：「一般門點了立刻鎖定，HOME 的檢查作廢，點 HOME 的人看到「已選了別的門」。最簡單，但後點的人可能贏過先點 HOME 的人。」）。

### 9. 出發檢查

- 題目：「從 B（或之後各站）關門出發時，還要不要先暫時載入 A 檢查？M7 會先檢查（約 0～10 秒，提示「正在檢查原艙…」），A 不能回就拒絕出發；M8 改成 A 不能回只鎖 HOME 門，出發本身不再需要 A。」
- 使用者選：「不檢查，點 HOME 才查（建議）」。
- 選項說明：「關門直接出發；點 HOME 門時才檢查 A，不能回就鎖住並說明原因（和 M7 點 HOME 門時的檢查相同）。出發最快、少一次載入 A；A 的狀態在出發到點門之間也可能變，出發時的檢查本來就不是最終結果。」
- 未選：「檢查但不擋」（說明：「照 M7 先檢查 A，但不拒絕出發；A 不能回時，出發當下提示「原艙目前不能回，回家門會鎖住」。多一次延遲，但進走廊前就知道。」）。

### 10. 已去過的宇宙

- 題目：「一般門裡「已去過的宇宙」這類候選，現行程式（M4～M7，從 A 出發就是這樣）的範圍是「整個存檔已發現的宇宙」，包含別座艙發現、這座艙沒去過的。M8 要沿用嗎？」
- 使用者選：「沿用現行（建議）」。
- 選項說明：「範圍不變：整個存檔已發現的宇宙，只排除當站與 A。從 A 與從投影出發一致，不改已出貨的行為。抽到別座艙發現的宇宙時，會在那裡新蓋投影（投影會清空該處容器，已知行為）。」
- 未選：「只限這座艙去過的」（說明：「改成只抽這座艙去過的宇宙。從 A 出發的行為也會跟著改；要替 discovery 加上艙的欄位與舊存檔的移轉規則。」）。

## 範圍摘要（controller 的整理，以上方原文為準）

- 從 B（及之後各站）的投影艙出發時，走廊同時有 M7 的 HOME 門與一般候選門。一般門的規則照 M7 note 範圍裁示第 15 題「一律以 B 為準」，並依第 2 題選項說明「每一站的投影艙都以自己所在的宇宙為準」推廣到每一站（下列的「當站」）：
  - 原艙門直接打開、不穿越，代表留在當站；
  - 「同 seed」類的新宇宙以當站的生成設定為基準；
  - 「已去過的宇宙」排除當站本身，也不包含 A（回 A 走 HOME 門）；
  - 走廊中途取消或藥效到期，回到當站。
- 可以一直往下走（C→D→…），不計站數。
- 任何一站的 HOME 門都回原艙 A 同座標；HOME 門鎖住的條件照 M7。
- A 斷電、停用或結構不完整時只鎖 HOME 門，一般門照常（M7 note 範圍裁示第 14 題細節 a 的最後一句「到第二個 milestone 走廊有其他門時，改成只鎖回家門。」）；A 被拆除時，這座艙所有投影都變成 Dead Chamber、不能再出發，拆除當下已在進行的一般門旅程照常走完，已選 HOME 門的照 M7 停止回程（第 7 題）。
- 從投影艙關門出發時不檢查 A；點 HOME 門時才檢查（第 9 題）。點 HOME 門就先占住這次選擇，檢查期間其他人點一般門被拒並提示；A 檢查失敗就放開（第 8 題）。
- 「已去過的宇宙」維持整個存檔已發現的宇宙，只排除當站與 A（第 10 題）。抵達以前去過、已有同艙 COMPLETE 投影的宇宙時，現行程式只修補外殼、Controller 與門並保留艙內（盤點報告問題 7，`ProjectionWriter` 的 REPAIR；讀碼，未實跑）。
- 沿用 M7 範圍裁示第 8 題：同一座艙的所有端（A 原艙與各站投影艙）同時只能有一趟旅程。這一條使用者本輪沒有重新作答，是 controller 依 M7 裁示的沿用。
- 一次做完再合併 main。

## 沿用 M7 的常駐規則（第 5 題「全部沿用（建議）」）

以下是第 5 題①～⑥在 M8 的對應。對應方式與 M7 專屬字眼的換算是 controller 依第 5 題選項說明所寫，不是使用者逐條裁示；各規則的原文在 AGENTS「目前接手入口」下方的各常駐規則段與 M7 note。

- ① 只以 Windows 驗證：AGENTS「Windows 優先驗證（使用者 2026-11-24）」段原樣沿用。結案只要求本機 Windows 門檻與 CI 的 Windows 各 job success；Ubuntu 結果一行照錄、不採計、不修。
- ② AccessDenied：AGENTS「M7 Windows atomic-move AccessDenied 單次重跑規則」連同 2026-11-25 擴充與 2026-12-01 額度改兩次，原樣沿用：唯一起點是真實 AccessDenied（含追得到的連坐）時，同一個 code pin 可換新 nonce 自動重跑 2 次，第 3 次停下回報；只改 docs 不重置次數。額度是每個 M8 code pin 各 2 次，M7 各 pin 的計數不帶入 M8。
- ③ M5 熔岩偶發：AGENTS「M5 投影不變格熔岩偶發的 CI 處理」與「…本機完整 run-all 處理」兩段原樣沿用（只限完全相同的簽章）。本機完整 run-all 的重跑額度是每個 M8 code pin 1 次，M7 的計數不帶入。
- ④ CI 單一 job 重跑：AGENTS「M7 CI 單一 job 偶發失敗重跑一次」段，依 2026-12-05 第 1 題裁示以 commit 計：每個 commit 一次（含只改文件的 commit）；需有證據指向環境，第二次或追不到環境證據就停下。
- ⑤ 收斂與節奏：AGENTS「M7 完成定義與收斂」與「M7 執行節奏」兩段。M8 的對應：
  - 完成定義（收斂裁示第 0 條）四件事：(a) 玩家能用正常操作（紅石、親手關門、點門、過膜）從 B（及之後各站）經一般門到下一個宇宙，並能從任一站經 HOME 門回到原艙 A，看得到提示；(b) 最終 code pin 的本機 Windows 完整 run-all 自然 `END ALL exit=0`，同 SHA CI 的 Windows 各 job 全 success；(c) 人工 smoke 有結果；(d) main ff-only 與 tag `m8`（實際執行仍各自另問）。不在這四件事裡的工作，除非是審查的 Critical／Important，一律不做。(a) 的措辭是 controller 對 M7 (a) 的換算，binding spec 起草時以本節為準。
  - 第 1、2 條（T7 的切片與原生鏈範圍）是 M7 T7 專屬，不直接沿用；M8 的切片、原生鏈與 mutation 範圍由 spec 與 plan 定、經審查，mutation 只做 plan 列出的項目。
  - 第 3 條：不回補 M7 的證據，M7 未勾的核取框維持現狀與行末註記；M8 也以各 task 的結案為準，不以核取框數量為準，M8 前面 task 的證據同樣不回補。
  - Minor 的處理：以 M7 原文為準（第 5 題選項說明「①～⑥照 M7 原文沿用到 M8」）。題目⑤的「Minor 只進技術債表」是 controller 的簡述；M7 原文有兩處：執行節奏（2026-11-29）的「Minor 不送複審：同輪修或併下一片 Step 0」（這一條在 AGENTS 標為 M7 controller 的落實，不是使用者原話），以及收斂裁示第 5 條「Minor 記入第 4 條的表，不修」（只講整分支審查）。M8 的讀法（controller 的讀法，不是使用者裁示）：各片審查的 Minor 可同輪修或併下一片 Step 0，不送複審；task 結案時仍沒有做的，以及整分支審查的 Minor，列進本檔「M8 已知限制與技術債」表（一行一項），不修。這與 M7 技術債表表頭的做法一致（「已在後續片處理的 Minor 不列」）。收斂裁示第 4 條本身是 M7 T8 的指定清單，不直接沿用。
  - 第 5 條（T8 只做的事）：M8 的最後一個 task 比照辦理（最終 code pin 之後只有 docs 時沿用該 pin 的完整回歸與同 SHA CI；交付負控只補沒涵蓋的；整分支規格、品質兩席並行；人工 smoke 清單；文件；main、tag、工作樹退役各自另問）。
  - 第 6 條：`m7-ci-gametest.ps1` 只讀 `latest.log` 的限制還沒修，「完整回歸不得跨本機午夜」照舊是 controller 的執行規則。
  - 第 8 條：每片 1 個實作加規格、品質 2 席審查並行；fix round 只由提出的那一席窄審；盤點與彙整由子代理自己讀檔，不再往下開子代理；每個 task 的結案文件一次，一個起草加一席審查；note 的結案節只記最終證據。
  - 執行節奏（2026-11-29）：權限內自己決定並記錄、Minor 不送複審（同輪修或併下一片 Step 0）、兩席並行、push 後不等同 SHA CI 就開下一片（CI 在背景讀回，各片結案仍以自己的同 SHA CI 為準）；安全底線不變（不假造、原判保留、git 規則、額度、權限）。
  - 第 9 條其餘的底線照舊：Critical／Important 清零才往下、原判保留、不假造、git 規則。
- ⑥ 仍要問使用者：改 spec、縮小驗收、放寬時限、加 CI 段，以及「改 T4 檔」。「T4 檔」在 M8 的範圍（controller 的對應，不是使用者裁示）：
  - 範圍：M7 Task 4 新增的 HOME 收尾核心 `src/main/java/dev/quantumchamber/collapse/HomeClosure.java`、`HomeRootFence.java`；M7 期間同樣被稱為 T4 檔的 `HomeRootTickets.java`（M7 note T7-1 D-4）；T4 的 testmod 檔 `M7HomeClosureGameTests`、`M7HomeClosurePhases`、`M7HomeChainPhases`（M7 plan :912）、`M7HomeCloseWindowMixin`、`M7HomeFenceStartupProbe`、`M7HomeReceiptWindowMixin`、`M7NativeSaveFault`（T4 P2 的故障注入）。
  - 不算在內：T4 修改過的共用檔（例如 `SuperpositionSessionManager`、`OriginDoors`、`SessionRecoveryState`），以及 T4 新增、之後被 T7 依 M7 plan :372 修改的原生 probe 入口 `M7HomeProbe`。依據是 M7 的實際做法：T6-4～T7-2 依 plan 修改過 `SuperpositionSessionManager`（例如 `f3c0399`、`6daad7f`）與 `OriginDoors`（例如 `0928b30`、`516fee5`），沒有另問。
  - M7 的 `f3c0399`、`6daad7f` 也依 plan 改了 `HomeClosure`，同樣沒有另問；M8 對上列核心檔要求「plan 列出也要問一次」，比 M7 的實際做法嚴，這是 controller 的選擇。
  - 做法：M8 plan 若列出要改上列的檔，在 plan 審查清零之後、實作之前，就這些檔問使用者一次；plan 沒有列出、實作中才發現要改時，改之前先問。plan 由 controller 撰寫與派審，所以不以「plan 已列出」當成授權。
- M8 新增（使用者 2026-12-07，不在第 5 題之內）：完整回歸變慢逾時，每個 code pin 可重跑 1 次，條件見 AGENTS「M8 完整回歸變慢逾時的單次重跑規則」段。
- M7 GameTest 的段：既有 M7 七段（`Main`、`Corridor`、`Select`、`Passage`、`HomeDoor`、`Entry`、`EntryTrip`）與 `Scale` 照跑。M8 新增的 GameTest 放進所屬類別的段；要新增 M8 段時依⑥先問使用者（AGENTS「M7 驗證分段與新案放段」段的放段原則與加段接線照用）。Windows default GameTest 步驟上限 45 分鐘、Ubuntu 略過沒有本平台案例的段，都照現行設定。
- 「完整回歸不得跨本機午夜」：controller 的執行規則，照 AGENTS 該段執行，直到腳本修好。

## 不在 M8 範圍

- 11-18 列為「放 M8」的四項，依第 1 題改到下一個 milestone：停用與拆除權限、離線參與者、原地重建艙、等待上限與狀態提示。下一個 milestone 的名稱與範圍另和使用者確認。M7 spec v1.6 E 節寫的「原地重建屬 M8」「權限屬 M8」也因此改到下一個 milestone，M8 spec 要寫明這一點。
- 只記為已知行為（M7 spec v1.6 E 節，照舊）：PREPARE 無限等待、投影清空容器、不調整 Y；還沒選門就被系統整組送回艙內之後可能立刻再出發。
- HOME 門「回上一站」、限制只到 C（第 2、3 題未選）。
- M7 note「不在 M7 範圍」節列為未排程或另開的：在 B 新蓋的艙作為新起點；艙的外觀與結構改版；完整狀態提示與探險紀錄；專屬 Nether／End family（`FamilyCapabilityVersion` 維持 0，平行宇宙只有主世界）；可逆佔位、自選已知航路、任意生物或載具旅行。
- M7 技術債表的項目（M7 note「M7 已知限制與技術債」節）不在 M8 範圍，除非 M8 的審查判為 Critical／Important。

## 流程

來源：使用者 2026-12-06 貼入本對話的接手提示詞（由前一個 controller 對話起草，比照 M7 note「流程指示」節的前例）。相關原文：

- 「Step0（只改文件）：在新分支補記上面兩項 12-05 裁示與 M8 範圍裁示原文，更新 AGENTS 入口與「正確工作區」；一席審查後 commit、push。」
- 「binding spec → 獨立審查 C/I 清零 → plan → 獨立審查 C/I 清零 → Subagent-Driven Development。每片一個 implementer，規格、品質兩席並行審查；fix round 由原 implementer 修，由提出問題的那一席窄審；Critical／Important 清零才進下一片。」
- 「production 改動走完整門檻：具名 RED→GREEN、plan 列出的 mutation、focused、Windows 本機完整回歸（pwsh -NoProfile -File scripts/verification/run-all.ps1，要自然 END ALL exit=0）、push 後同 SHA CI 的 Windows 各 job success。只改測試、腳本或文件：一席審查＋定向驗證＋CI。」
- 「跑任何會做 W10 preflight 的入口之前，照 scripts/verification/README.md 核對 W10 producer，console 用 UTF-8（code page 65001）。」
- 「正常 push 有持續授權。合併 main、打 tag、人工代操作、退役 worktree、刪除備份，各自另問使用者。」
- 「改 spec、縮小驗收、放寬時限、加 CI 段，都要問使用者。」

controller 的讀法（不是使用者裁示）：

- 審查清零就接著做下一步，不另等整份 spec 或 plan 的核可（比照 M7 流程指示「審查清零就直接往下做（建議）」）；本檔未涵蓋、需要使用者決定的玩法問題才停下詢問。
- 「只改測試、腳本或文件：一席審查＋定向驗證＋CI」與 production 的完整門檻並列，讀為免 mutation 與本機完整回歸（和 M7 note「流程指示」節沿用自 M6 B+C 的那一條相同）。
- binding spec 路徑 `docs/superpowers/specs/2026-12-06-m8-continuous-travel-design.md`，plan 路徑 `docs/superpowers/plans/2026-12-06-m8-continuous-travel.md`；SDD workspace `.superpowers/sdd/2026-12-06-m8-continuous-travel/`（gitignored）。

## M8 已知限制與技術債

| 項目 | 類別 | 出處 |
| --- | --- | --- |
| M7 Entry 段既有案 `select_check_messages_follow_root_status_and_building_hint` 在 CI 卡在原版區塊生成載入 Allay 實體的同步 `getChunk`（隨機地形觸發，推論；未查是否原版已知問題，也未查同一卡住在一般遊玩是否會發生；堆疊中有 testmod `paceTick`，未驗證與卡住無關） | 腳本與測試整理 | 本檔「Step0 的同 SHA CI」節；controller 決定 |
| 經 Controller 方塊右鍵關門時，拒絕原因的提示（`m7.chamber_busy`、`m7.entry_unverified`，以及 T6 起的 `m8.dead_chamber`）立刻被「艙門已切換…」蓋掉；點門板關門看得到。M7 既有的行為（讀碼）。**T15 已修正**（`eb2ed55`）：按 Controller 關門時這三則都看得到（人工 smoke H05 重驗 PASS，另兩則由 GameTest 驗；見本檔 T15 結案節的「H05」） | 玩家可見的限制（T15 已修正） | T6 草稿審查；controller 決定不在 T6 修（不是使用者裁示；2026-12-07 約 16:30 在對話中告知使用者，尚未回覆）；T15 人工 smoke H05 FAIL 之後，controller 改判為 production bug、在 T15 修正（不是使用者裁示） |
| 候選資料檔（discovery 或 entropy）遺失或損壞時，投影艙不能出發，也就走不到 HOME 門；M7 在同樣情況下可以回家（T6 起，讀碼）；重啟不會恢復，要還原存檔備份。spec 第 4 節要求出發時凍結 watermark 與 entropy 指紋，放行要改資料契約 | 玩家可見的限制 | T6 備稿；controller 決定（不是使用者裁示；2026-12-07 約 16:40 在對話中告知使用者，尚未回覆；「重啟不會恢復」於約 18:06 補告知） |
| 走廊的 checked 寫入結果不明（例如 AccessDenied）之後、下一次存檔之前，走到換頁點的整組人會被送回當站，不遺失物品，之後可以再出發（讀碼與推論，未實測）。若那次寫入其實已經落盤，要重啟伺服器才能繼續（spec 第 14 節）。M7 的回程走廊就有這條路徑；T7 起每一頁都寫 journal，遇到的機會變多（推論） | 玩家可見的限制 | T7 備稿；spec 7.4 情況二、第 14 節；controller 決定（不是使用者裁示；2026-12-07 約 17:30 在對話中告知使用者，尚未回覆；「已經落盤要重啟」於約 18:06 補告知） |
| 根目錄 `README.md` 的「M7 正規回程」節仍寫 M7 的出發規則（兩端都要有電、先檢查原艙、走廊其他門位是牆），與 T6 起的 feature 分支不符 | 文件 | T6 規格席 minor-2；T15 更新，合併 main 之前處理；T15 結案文件已更新（「M7 正規回程」節標「M8 起」的幾點，另加「M8 連續穿越」節） |
| 選定一扇門之後，還沒返還的參與者再點其他門，看不到「候選已鎖定。」：選定後系統凍結他們的互動，封包到不了門（讀碼；伺服器互動層有測試）。M4 起就是這樣；使用者 2026-09-30 對 M4 的走廊決定依設計更正人工預期（`docs/manual-acceptance/2026-09-24-m1-m4-manual-acceptance.md` :461），M8 沿用。M8 spec 3.2 與 :807 的字面沒有寫這一點，使用者 2026-12-08 同意補寫，已寫入 spec 修訂節 E-4（2026-12-08） | 玩家可見的限制 | T8 草稿審查；controller 決定不改（不是使用者裁示；2026-12-07 約 21:23 在對話中告知使用者；使用者 2026-12-08 同意補寫 spec 字句） |
| 有人正在選 HOME 門時換頁，這次檢查會作廢而且沒有提示，要再點一次（沿 M7，讀碼） | 玩家可見的限制 | T8 備稿；controller 決定（不是使用者裁示；2026-12-08 04:31 在對話中告知使用者，尚未回覆） |
| M5 的 A→B 寫投影失敗而進 SEALED 之後，沒有人主動重寫投影 ledger，要等有人重新進艙、另一趟旅程或重啟；期間全服的投影艙可能被判成未核實（讀碼）。M8 的一般門列由 T10 自己收斂，不含 M5 的列 | 既有行為 | T10 草稿審查；controller 決定不在 M8 改（不是使用者裁示；2026-12-08 04:31 在對話中告知使用者，尚未回覆） |
| 旅程已經開始收尾，但當站投影艙的外殼、門或 Controller 一直不完整，或它的存檔資料一直讀不到、對不上時，整座艙（含原艙與其他投影艙）持續忙碌，恢復正常才會收尾，沒有別的解除方式。投影艙的外殼受保護，平常不會壞；真的壞了，玩家放方塊或用 `/setblock` 也補不回來（讀碼），要用外部工具或還原備份。M7 的回程就是這樣，T9 起一般門旅程相同（缺一格牆、補回才收尾有 GameTest，其餘讀碼）。T11 起，一般門旅程在通道剛好到期的那一刻若當站紀錄已永久失效，改成先封存，可以走原艙的解除路徑；參與者關門、當站斷電或結構壞掉、全員跨越（到期之前就收尾的）、開服時正好開著通道這幾種仍照舊（讀碼） | 玩家可見的限制 | T9 備稿與文件審查；controller 決定其餘情況不在 M8 改，T10 結案時決定 T11 只改到期那一種（T11 備稿第 1 節第 3 點）（都不是使用者裁示；2026-12-08 07:28 在對話中告知、07:37 更正「修好就會解除」的說法並建議不加解除方法，使用者尚未回覆；到期那一種的改動 2026-12-08 約 23:05 在對話中告知，使用者尚未回覆） |
| 通道開著時當站斷電或結構壞掉，通道會結束；如果這個結果還沒存檔就停服，重啟後收據記的原因是「重啟關閉」，不是「當站停止」（沿 M7，讀碼）。對玩家都是通道關閉、當站門打開；差別是重啟時不在線的人看不到「量子通道已關閉。」 | 既有行為 | T9 備稿；controller 決定不改（不是使用者裁示） |
| 一般門旅程改門失敗與收尾的部分 log 仍寫「回程的 B 門」「回程…」（帶 session UUID），管理員可能誤以為是回家旅程出錯。T15 人工 smoke 另看到出發、選門之後與收尾也沿用回家旅程的字句：從投影艙出發記「HOME 入場已 checked ARMING（Entry=B）」，選一般門之後記「HOME 選定之後的保留式清理完成」，收尾記「回程已收尾…（ALL_CROSSED）」（證據夾 `logs/r1-client-session1-latest.log`） | 腳本與測試整理 | T9、T10 備稿；controller 決定不改（不是使用者裁示）；出發、選門之後與收尾的字句是 T15 人工 smoke 的觀察，controller 決定補進本列（不是使用者裁示） |
| 一般門旅程通道剛好到期的那一刻，若當站有電、結構完整而紀錄已永久失效，就先封存；全員都已跨越、還沒收尾時也一樣，已經在新宇宙的人也會看到「量子通道無法開啟，已封存。」（讀碼；觸發條件很窄）。改成照全員跨越收尾的話，當站紀錄恢復之前會停在收尾，沒有原艙的解除路徑，所以保留 | 玩家可見的限制 | T11 審查 `PRODUCTION-01`；controller 決定保留（不是使用者裁示；2026-12-08 約 23:05 在對話中告知，使用者尚未回覆）；T15 已寫進 README 的「M8 連續穿越」節 |
| 一般門旅程因目的宇宙建不起來而封存（每次開服之後重試）時，若當站的紀錄也一直錯配或損壞，每次重試都停在同一個原因，走不到改封永久原因；原艙不能解除，整座艙一直忙碌（讀碼）。spec D-33 的改封要先走到準備，要關掉得改 spec | 玩家可見的限制 | T11 備稿審查（規格席 M-3）；controller 決定不改（不是使用者裁示；2026-12-08 約 23:05 在對話中告知，使用者尚未回覆） |
| 一般門旅程開過通道之後，當站紀錄讀不到而封存：不重開通道，要等下次開服、當站讀得到時才收尾，期間整座艙忙碌（GameTest 只模擬同一個 JVM 內的開服） | 玩家可見的限制 | spec 第 14 節已列；T11（2026-12-08 約 23:05 在對話中告知，使用者尚未回覆） |
| 一般門旅程永久封存之後（目的地已有別座艙的投影、選中的已知宇宙已不能去、當站紀錄錯配或損壞、傳送無法回滾），這一趟的紀錄一直留著，當站與同艙其他投影艙都不能再出發；管理員能做的是停用原艙並讓它沒電，之後拆掉原艙（M7 v1.6 D 的解除路徑，GameTest）。給管理員的說明要寫清楚 | 文件 | T11 備稿；T15 已寫進 README 的「M8 連續穿越」節（2026-12-08 約 23:05 在對話中告知，使用者尚未回覆） |
| 投影艙第一次出現時，死者的經驗可能併進範圍外剛好在旁邊的舊經驗球，留在艙外。極端情況：死者只擦到範圍邊緣、死在範圍外，落點旁邊剛好有一顆條件相符的舊球（讀碼推論） | 玩家可見的限制 | T12A 審查 `SPEC-04`；controller 決定不改程式（不是使用者裁示；2026-12-09 14:1x，controller 在對話中告知）；T12A 結案時寫入本表（原交接 T15，M8 SDD `t12a/impl/t15-limitations.md`） |
| 投影艙第一次出現時移除村民，它在範圍外的床、工作站與集會點不會釋放，村裡其他村民之後認領不到（讀碼推論） | 玩家可見的限制 | T12A 審查 `PRODUCTION-02`；controller 決定不改程式（不是使用者裁示；2026-12-09 14:1x，controller 在對話中告知）；T12A 結案時寫入本表（原交接 T15，M8 SDD `t12a/impl/t15-limitations.md`） |
| 投影艙第一次寫入中途失敗（WRITE_FAILED），或 Controller 那一格寫不成（VERIFY_FAILED）時，已寫的格可能在人身上：他不會被 R-1 致死、物品不會移進艙內，照原版窒息（可能死亡，掉落物被推出外殼），也可以自己挖出。只發生在寫入失敗的故障路徑；依 spec 修訂 R-1 第 1 點，第一次出現以 Controller 寫成為準。補充 spec 修訂 R-5「寫到一半出錯」的「還沒有人死」：人不會被 R-1 致死，但會照原版窒息（讀碼推論） | 玩家可見的限制 | T12A 窄審 `PRODUCTION-F1-01`；controller 決定不改程式（不是使用者裁示；2026-12-09 14:1x，controller 在對話中告知）；T12A 結案時寫入本表（原交接 T15，M8 SDD `t12a/impl/t15-limitations.md`） |
| 沒有測試殺手、只靠讀碼的項目（T15 的讀碼清單）：T12 的 SOURCE 重做等當站恢復超過 600 tick 的 WARN（`TechnicalWait` 的門檻由 `M7HomePassageDecisionTest` 驗，分支與字句只讀碼）；T12A 已知沒有殺手的 7 項（plan Task 12A 表中的 5 項，最後一項另含「存檔 WARN 的去重鍵不帶玩家」（fix1 `PRODUCTION-05`）；另加「INFO 的條件只看死者」與「移除數、例外 WARN 的計法」） | 腳本與測試整理 | T12 審查 `SPEC-01`＝`TESTS-01`；T12A 審查修正；清單在 M8 SDD `t12a/impl/mutate_list.py`；T15 沒有逐項另讀，留在表內（整分支兩席沒有逐項讀這份清單，相關的只有規格席判 R-1 第 10 點的 INFO 條件符合、品質席判各段等待的 WARN 都有上限且每段只記一次；見本檔 T15 結案節） |
| testmod 有大段重複：`M7ExplorePhases.java` 的 `fixture()`／`offers()` 與 `mismatchStation()` 重寫了 `M7ExploreFixture` 的 `collapsing`／`offers`／`mismatchStation`；`doorCell`、`homeDoorCell`、`walk`、`click`、`homeTicket`、`rootLeasePresent`、`startupInstance` 照抄 corridor 與 transfer 族。production 改了相關不變量時要同步修三到四份，漏改的那份會失敗，或在錯誤前提下通過 | 腳本與測試整理 | T13 審查 M-8；controller 決定只記入本表（不是使用者裁示）；審查建議 T15 之後抽出共用的 package-private helper |
| `M7HomeEntryTripGameTests.java`（`2bcaf71`）:867 的註解寫「tickLimit＝實測最長一次 ×1.5 取整」，同檔 :83-84 的 Javadoc 把 D5 寫成「准許調高到實測最長一次 ×1.5 取整」（D5 字面是「＝」），寫實測最長 334 tick（×1.5＝501）低於原本的 4000、所以維持 4000，沒有寫這是 controller 接受的偏離與 CI 的理由（`2bcaf71` 的 CI 實測 997 tick）；實際是 `@GameTest(tickLimit = 4000)`，兩處說法不一致。另外 T14 修正輪 2 的 batch 定向實測最長是 335 tick，Javadoc 的 334 差 1（不影響維持 4000 的結論） | 腳本與測試整理 | T14 結案文件起草時發現；controller 決定記入本表（不是使用者裁示） |
| `M7ExploreRunBase` 的 `committed()`、`destinationId()` 失敗訊息仍帶「M8_T13」字樣（T14 的 `3f51701` 只搬移、不改字串），explore-trip 族的 fixture 失敗時也會印，讀 log 時可能誤以為是 T13 的列 | 腳本與測試整理 | T14 實作報告第 5 節；controller 決定記入本表（不是使用者裁示） |
| 原生第 8 列 `formal-continuous-trip` reopen 的 `originalPlayerStill`、`noNewSid` 只是靜止見證：reopen 時 P1 在 A 的門口、C 沒有人，不論 C 的 latch 是否生效都不會有新 SID。C latch 的狀態由 `cLatchFromDisk` 驗，效果由 `formal-home-trip` 與 GT 的 `homeReentry` 驗；要有辨識力得讓 P1 走進 C 艙並改 runner 的終局世界契約 | 腳本與測試整理 | T14 審查 M-4；controller 決定不改判定、記入本表（不是使用者裁示） |
| V11 GT 的「EXISTING 至少一筆」依賴候選抽樣（每個存檔的 entropy 不同），理論上可能 0 筆而假失敗；pool 含 B、走廊候選數百筆，實測 63～76 筆，機率可忽略 | 腳本與測試整理 | T14 審查 M-1 的修正（實作報告第 7 節的疑慮）；controller 決定記入本表（不是使用者裁示） |
| 從投影艙出發、候選全是「新的宇宙」的走廊，ledger 約 3945 筆（journal 裡只有這一列時；同一存檔還有其他旅程時更少）就用到 16 MiB 的 journal 預算，之後候選追加回 `CapacityExceeded`、依退避重試，新門不再出現；回家門與已發佈的門照常。spec 第 14 節寫「容量到 4096 筆之後，則完全沒有新門」，這種走廊實際碰不到 4096 | 玩家可見的限制 | T15 整分支規格席 M-2；plan「T2～T4 期間的調整」（4096 筆全是 NEW 約 17.4 MB）；controller 決定記入本表（不是使用者裁示），不改 spec（改 spec 要問使用者）；T15 已寫進 README 的「M8 連續穿越」節 |
| 投影艙出發在暫占之後被拒（例如候選資料檔損壞，或走廊頁、pin 容量用完）時，Controller 每次 scheduled tick（20 tick）都再走一次：暫占（撤銷 A 的斷電協調結果）→ 讀 discovery 與 entropy 兩個檔 → 拒絕 → 取消暫占。玩家沒有提示，比較器停在 7，看起來像正在出發；WARN 依「艙＋原因」去重，只在 checked ARMING 成功或停服時清除，之後同一原因再發生不會再記。加 actionbar 要改 spec 第 10 節 | 玩家可見的限制 | T15 整分支品質席 M-1；controller 決定記入本表（不是使用者裁示），不改程式；T15 已寫進 README 的「M8 連續穿越」節 |
| 只量了 journal 預算的成長計算（`M7ExploreBudgetScaleTest` 只計 `reserve`），沒有量整筆 journal 寫入的耗時：每筆 HOME 寫入都先編碼整份 journal 跑 `requireReserved`，寫出時再壓縮、解壓、strict decode 全部列並再跑一次 `requireReserved`。M8 讓大的候選 ledger 成為常態，多人同時走長走廊時，每筆寫入的 server-thread 耗時大約與 journal 總大小成正比（量測缺口，沒有證據顯示會卡頓）。審查建議在 Scale 段加端到端計時 | 腳本與測試整理 | T15 整分支品質席 M-2；controller 決定記入本表（不是使用者裁示） |
| `HomePassage.java` 2209 行，`Row` 有 40 個以上的欄位，HOME、一般門、SOURCE 三種旅程以 `state.general`、`stays(row)` 在 `seal`、`sealedDoor`、`reopen`、`cross` 等共用方法裡分支 34 處；改共用步驟可能連帶影響另一種旅程。審查建議 M8 之後把一般門（RESOLVE、目的端、跨越）與 SOURCE 收尾抽成各自的協作類別 | 程式整理 | T15 整分支品質席 M-3；controller 決定記入本表（不是使用者裁示） |
| production 留有只供測試的接點：`CollapseService` 的 `writeStep`、`writeMode`、`conflict`、`volumeChunks` 與 `PassageService.arrivalKey` 只委派給 `DestinationPreparer`／`UniverseCrossing`；`CollapseService.ready(…, UniverseId id)` 的 `id` 已不用，為了 testmod 的 `CollapseReadyHoldMixin` 保留；`CorridorGeometry.Builder(…, boolean home)` 只留給 `M7HomeDoorLayoutTest`（分不出 M7 與 M8 走廊）；`CorridorPageManager` 的 `Build`、`Space` 放寬成 package-private 供 JUnit 使用 | 程式整理 | T15 整分支品質席 M-4；controller 決定記入本表（不是使用者裁示）；審查建議 M8 之後改測試、移除委派與 boolean overload，不在 T15 動 production |
| 同一位玩家在同一個 tick 內，先用門板關門得到提示、又按 Controller 切換門，那一次不送艙體狀態字句（`consumeClosedDoorNotice` 的記錄只鍵玩家與 tick，不鍵 Controller 位置，也不在門板路徑清除）。實際操作幾乎不會發生；GameTest 在同一個同步回呼裡多次互動時造得出來。審查建議在 `toggle` 之前先清一次記錄，或讓門切換的結果帶「已提示」 | 玩家可見的限制 | T15 H05 修正規格席 M-1＝品質席 M-1；controller 決定記入本表（不是使用者裁示），不改程式（改 production 要再走完整門檻） |
| `onPlayerClosedDoor` 在 actionbar 沒有真的送出時（`M7HomeFeedback.actionbar` 接住例外、只記 DEBUG）仍寫下記錄，Controller 因此也不送一般字句，玩家什麼都看不到；修正前至少看得到一般字句（極罕見） | 玩家可見的限制 | T15 H05 修正品質席 M-2；controller 決定記入本表（不是使用者裁示），不改程式 |
| `ChamberSessionGateway` 的 `onPlayerClosedDoor` 與 `consumeClosedDoorNotice` 是一對：測試裡的 decorator（`M1ChamberGameTests`、`M6UniverseGameTests` 的 gateway）目前都沒轉送 `onPlayerClosedDoor`，所以安全；將來轉送卻忘了轉送 consume 時，H05 會悄悄復發，Javadoc 沒寫。另 `SuperpositionSessionManager` 新欄位寫 `java.util.UUID` 全名（同檔已 import） | 程式整理 | T15 H05 修正品質席 M-3；controller 決定記入本表（不是使用者裁示），不改程式 |
| `M7HomeEntryGameTests.requireCloseHint` 的斷言 `!overlays.isEmpty() && overlays.getLast().equals(expected)` 已被 `overlays.equals(List.of(expected))` 涵蓋，可以簡化 | 腳本與測試整理 | T15 H05 修正品質席 M-4；controller 決定記入本表（不是使用者裁示），不改測試 |
| `M7HomeEntryGameTests.requireNoticeScoped` 的 Javadoc 沒寫兩個前提：(a) 原生入場的 operator 人不在 B 世界，Controller 的互動仍受理；(b) B 艙的狀態不是 PASSAGE，開門字句才是 literal。之後門的互動加上距離或世界檢查，或這個案例的狀態改成 PASSAGE，斷言會誤報；前提只寫在修正輪 1 的報告與窄審（M8 SDD `t15/fix-h05-fix1-report.md`、`t15/fix-h05-review-quality.md` 末節） | 腳本與測試整理 | T15 H05 修正輪 1 品質席窄審 M-1；controller 決定記入本表（不是使用者裁示），不改（改了會換最終 code pin） |
| spec 第 12 節的修改範圍表沒有列 `ChamberControllerBlock.java`（`ChamberSessionGateway.java` 寫「若需要」），`chamber_busy` 一併修也沒有 D 編號；H05 修正的範圍（三則提示、新增 `consumeClosedDoorNotice`）只記在本檔的 T15 結案節 | 文件 | T15 H05 修正規格席 M-2；controller 決定記入本表（不是使用者裁示），不改 spec（改 spec 要問使用者） |
| 按 Controller 開門時，畫面沒有艙體狀態的 actionbar，修正前後相同（證據夾的 `210147-QC_A-h05-retry-open.png` 與 `h05-recheck/221550-QC_A-r2-open.png`），所以不是 `eb2ed55` 造成的。照程式開門應送艙體狀態字句，可能另有路徑；原因未查明，不影響 H05 與任何一列的「應該看到」 | 玩家可見的限制 | T15 人工 smoke 的觀察；controller 決定記為既有行為、原因未查明、不追查並記入本表（不是使用者裁示） |
| plan 第 8 節的標題「人工 smoke（T15，Claude 代操作，開始前另問使用者）」是規劃時的原文，沒有改；代操作已由使用者 2026-12-09 20:3x 同意（只限 T15 這一輪） | 文件 | T15 結案文件起草時發現；controller 決定記入本表（不是使用者裁示） |

## 下一步

1. （已完成）Step0 `4561036` 已 push，同 SHA CI 47662929796 attempt 2 全 success。
2. （已完成）binding spec v1.5 採用。
3. （已完成）spec 採用的文件（spec、本檔、AGENTS）一席審查 C0／I1／M5（I-1：Step0 重跑的「環境證據」前提沒寫清楚）→ fix1 → 同席窄審 C0／I0／M1（Minor 同輪修）→ commit `efef17c`、push，同 SHA CI 47676899652 全 success。
4. （已完成）plan 採用，Q1～Q5 與「環境證據」已裁示；spec 勘誤節生效（spec 檔 SHA-256 變為 `AE882BB7379B3957D5084C3434A99BFC7555CD73AE2391BA443FCFE39DFD009F`，plan `8AF394B61E99652501F33E5C6027637AB5E436D65774C30D614CCD0028A50B9E`，本筆一起 commit）。
5. （已完成）plan 採用的文件一席審查 C0／I0／M3（Minor 同輪修）→ commit `db497d9`、push，同 SHA CI 47724909115 全 success。
6. （已完成）T1 結案，見「T1 結案（2026-12-07）」節。
7. （已完成）T2～T4 結案，見「T2～T4 結案（2026-12-07）」節。
8. （已完成）T5 結案，見「T5 結案（2026-12-07）」節。
9. （已完成）T6 結案，見「T6 結案（2026-12-08）」節。
10. （已完成）T7、T8 結案，見「T7、T8 結案（2026-12-08）」節。
11. （已完成）T9 結案，見「T9 結案（2026-12-08）」節。
12. （已完成）T10 結案，見「T10 結案（2026-12-08）」節。
13. （已完成）等投影艙區塊的測試修正 `12ec798` 與 T11 結案，見「T11 結案（2026-12-08）」節。
14. （已完成）T12A 的 spec 與 plan 修訂（含 T12 的 4 處勘誤）已在 T11 結案文件的下一筆寫入（2026-12-08；spec 文末的「修訂」節與 plan 的 Task 12A；要讓使用者知悉的事見「T12A 待使用者知悉（controller）」節）。接著做 T12（留在當站的門，Step 0 先收 T11 審查的 Minor），然後 T12A（投影艙出現時的粒子與佔位致死）。T12 接在 T11 之後是 controller 依 plan 續做，不是新的裁示；T12 之後加 T12A 是使用者 2026-12-08 的裁示。
15. （已完成）T12（留在當站）結案，完整回歸依使用者 2026-12-09 的裁示併入 T12A，見「T12A 結案（2026-12-09）」節的「T12：留在當站」。
16. （已完成）T12A 結案，見「T12A 結案（2026-12-09）」節。
17. （已完成）T13 階段二（當時 12 列，結果是 13 列，見下一點；使用者 2026-12-09 裁示加 `explore-unreadable-invalid`，V17 (c) 做不出來時再加一列原生）；Step 0（T12A 窄審只改 testmod 的三項，M8 SDD `t13/step0-from-t12a.md`）已提交為 `41446d7`，只改 production Javadoc 的三項延到 T15（見 `t15/from-t12a.md`）；備稿與草稿審查在 SDD `t13/`。Step 0 已由 T12A 實作者提交為 `41446d7`（由誰做是 controller 的決定）；以 Step 0 與 T12A 結案文件都在內的 HEAD 重建 T13 草稿（`t13/build.py <HEAD>` → `check.py`；驗證 README 已由 T12A 結案文件改動，不能用 T12A 的 pin `b10f596`），開工指示在 M8 SDD `t13/phase2-instructions.md`。T13 接在 T12A 之後是 controller 依 plan 續做，不是新的裁示。
18. （已完成）T13 結案（13 列；第 13 列是 V17 (c) 的原生替代；V17 (d) 沒有試做，交 V20 的既有案），見「T13 結案（2026-12-09）」節。
19. （已完成）T14（正式端到端與 `explore-trip` 族）。先做 Step 0，收 T13 審查的 M-3～M-7，以及 Step 0 `41446d7` 補審的 S0-M-1～S0-M-3（M8 SDD `t14/step0-from-t13.md` 與它的追加節；補審是 `t13/step0-review.md`，Approved with minor，C0／I0／M4，S0-M-4 不處理），只改測試與腳本；常數照 V17 (c) 的條件式是 86 列、172 phase（aggregate `summaries=10 rows=86 phases=172`）；備稿在 M8 SDD `t14/`。T14 接在 T13 之後是 controller 依 plan 續做，不是新的裁示。
20. （已完成）T14 結案（code pin `2bcaf71`；8 列；V11 的 GameTest 與原生都是正式操作 A→B→C→A），見「T14 結案（2026-12-09）」節。
21. （已完成）T15（收尾，plan Task 15）。第一筆 `766a7e8`（`docs(m8): T12A 窄審的 production Javadoc`）已提交：只改 `ProjectionArrival`、`ProjectionWriter` 的註解（M8 SDD `t15/from-t12a.md` 的三項，不改行為），`javap -c -p -s` 去掉 LineNumberTable 之後 7 個 class 逐行相同，`CollapseServiceTest` 29／29、`M7ExploreArrivalTest` 2／2。整分支規格、品質兩席審查（範圍 `acec10f..766a7e8`）都是 Approved with minor，C0／I0（規格 M2、品質 M4；M8 SDD `t15/review-spec.md`、`t15/review-quality.md`），Minor 由 T15 的文件處理；`2bcaf71` 由 T14 修正輪 2 的同席窄審涵蓋。人工 smoke 依使用者 2026-12-09 20:3x 原話「人工 smoke 由你代操作，繼續」以 `2bcaf71` 的 release JAR（SHA-256 `6E5A6DEE…6AE7`）代操作，證據在 repo 外 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-09-m8\`（`evidence-index.json` SHA-256 `9ED7C4F8…FB07`；結果整理在 M8 SDD `t15/smoke-results.md`）：H01～H03、H06～H09 PASS；H04 未驗——後半「檢查失敗之後兩人都能再選」已觀察到，前半做不出（HOME 檢查在一個 tick 內完成，做不出「已有人在選回家門」；自動測試有涵蓋）；H05 FAIL（原艙拆除後在 B 按 Controller 關門，Dead Chamber 提示被門切換字句蓋掉）。controller 判定 H05 是 production bug、在權限內修（不改 spec、不改字句；controller 的決定，不是使用者裁示），走 production 完整門檻與兩席窄審：RED `49234af`、修正 `eb2ed55` 已提交（M8 SDD `t15/fix-h05.md`）；修正的審查、H05 重驗與 tracked 人工清單的結果（目前仍是「未執行」）由 T15 結案文件記錄。之後以最終 code pin 跑完整回歸（M8 SDD `tools/start-full.ps1` 的跨午夜守門 275 分）與 `m8-accept-check.ps1`，最後是結案文件（一個起草加一席審查）。main ff-only、tag `m8`、工作樹退役各自另問使用者。T15 接在 T14 之後是 controller 依 plan 續做，不是新的裁示。
22. （已完成）T15 結案（最終 code pin `531cf14`；人工 smoke H05 的修正 `eb2ed55`；M8 的 T1～T15 都已結案），見「T15 結案（2026-12-10）」節。
23. （已完成）main ff-only 到 `197a132`、tag `m8`（使用者 2026-12-10 三題都選建議項）；已提醒使用者恢復 Remember 外掛。工作樹在本筆整合狀態文件 push 之後退役，見「最新：M8 整合與工作樹退役（2026-12-10）」節。
24. 下一步：和使用者確認下一個 milestone 的範圍與優先序；試玩版另問；main 是否前進到本筆整合狀態文件另問。
