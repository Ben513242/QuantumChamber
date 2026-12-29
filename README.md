# QuantumChamber

在 Minecraft 裡蓋一座 7×7×7 的量子艙，喝下量子態藥水、關上艙門，就會進入一條量子走廊；選一扇門，世界就塌縮成另一個平行宇宙。到了那裡，你身後會出現一座投影艙，可以從它回家，也可以繼續往下一個宇宙出發。

> **English summary:** QuantumChamber is a Fabric mod for Minecraft 1.21 and 1.21.1 (the same JAR). Build a 7×7×7 chamber, drink a Potion of Quantum State, close the door, and step into a quantum corridor; pick a door to collapse into a persistent parallel universe with freshly generated terrain (normal, amplified, large biomes, spiral, or flooded). The projection chamber that appears behind you takes you home or on to the next universe.
>
> - `/quantumchamber journal` lists the universes you have visited and their terrain type, and lets you pick one to return to.
> - Right-click a chamber controller with a spyglass to see whether it can depart, and why not.
> - When the passage opens, a chat message tells you what is right outside the door (lava, void, a long drop, water, or safe ground).
> - Terrain mods such as Terralith, Biomes O' Plenty and Tectonic work, as long as the overworld is a normal, amplified or large-biomes world. Superflat and single-biome worlds cannot open new universes.
>
> Requires Fabric Loader 0.17.2+, Fabric API 0.102.0 or later for your Minecraft version, and Java 21, on both the client and the server. Saves must be on a local Windows NTFS drive or a local Linux filesystem. With C2ME, set `replaceImpl = false` under `[ioSystem]` in `config/c2me.toml`. MIT licensed. The in-game text is available in English; the documents are in Traditional Chinese.

- 遊戲規則的完整說明：[玩家手冊](docs/player-guide.md)
- 每一版改了什麼：[更新紀錄](CHANGELOG.md)

## 世界觀

借用「薛丁格的貓」：盒子把裡面的人和外界隔開，人就同時處在許多種可能裡，因此打得開通往不同現實的門。

- **盒子**：就是量子艙。外層的自適應合金擋得住外界的破壞：艙有電或旅程進行中時，挖不動，爆炸也炸不掉。
- **藥**：只靠盒子還不夠，旅行者要先喝量子態藥水。艙要有電；全員帶著藥效進艙、從艙內關上門，就會進入一條量子走廊。
- **門**：走廊兩側的門通往數量龐大的現實，大多是已經存在的平行宇宙或全新的宇宙，也有少數的門哪裡都不去。選好一扇門，大家會先回到艙內；通往別的宇宙時，門口會變成量子膜，等它可以穿過再走出去，就到了那個宇宙的同一個座標。
- **投影艙**：到了另一個宇宙，身後同一個位置會出現一座投影艙，可以從它回家，也可以繼續前往下一個宇宙。
- **拆掉之後還能接回**：原艙被拆掉，它的投影艙就不能出發；在原本的位置、同一朝向重蓋一座，之後新艙抽到舊艙去過的宇宙時，會接管那裡的舊投影艙，讓它重新能出發。

## 下載與安裝

- 需要 Minecraft 1.21 或 1.21.1、Fabric Loader 0.17.2 以上、配合該版本的 Fabric API（0.102.0 以上）、Java 21。
- 從 [GitHub Releases](https://github.com/Ben513242/QuantumChamber/releases) 下載 `quantumchamber-<版本>.jar`，放進 `mods` 資料夾。
- **客戶端與伺服器都要裝，而且版本要相同。**
- **先備份世界。** 模組會在存檔裡寫自己的資料，開過之後不一定能退回舊版本，見手冊的[存檔、升級與降版](docs/player-guide.md#存檔升級與降版)。
- 有裝 C2ME 的話，要先改一個設定，見[和 C2ME 一起裝](#和-c2me-一起裝)。

## 快速上手

1. **材料**：在工作台合成。
   - 自適應合金：4 鐵錠＋4 黑曜石＋1 紫水晶碎片，做出 8 塊。
   - 量子艙門：4 合金＋4 紫水晶碎片＋1 終界珍珠，做出 5 扇。
   - 腔室控制器：4 合金＋1 終界之眼＋2 回響碎片＋1 紅石比較器＋1 紅石方塊。

   一座艙要 192 塊合金、25 扇艙門、1 個控制器。擺法看配方書，或手冊的[蓋艙與材料](docs/player-guide.md#蓋艙與材料)。
2. **蓋艙**：
   - 蓋一個 7×7×7 的空心立方體，外殼用合金。
   - 正面中央 5×5 放艙門。
   - 控制器放在門的正上方中央。站在艙外、面向門放下，它才會朝外。

   艙可以蓋在主世界、地獄、終界，但**只有主世界的艙能前往平行宇宙**。
3. **藥水**：在釀造台把粗製藥水加回響碎片，得到量子態藥水，效果 3 分鐘。每人至少帶兩瓶：去一瓶、回一瓶。
4. **供電**：在控制器旁接拉桿或紅石方塊。控制器旁的比較器讀得到狀態：0 沒電或結構不對、3 待機、7 條件都齊、11 旅程進行中、15 通道可以穿過。
5. **出發**：
   - 在艙外右鍵控制器或艙門開門。
   - 全員喝藥、進艙，從艙內右鍵艙門或控制器關門，就會進入量子走廊。只差關門時，會聽到一聲紫水晶輕響。
   - 不能出發時，畫面下方會寫原因。
6. **選門**：
   - 右鍵走廊兩側任何一扇門，大家會先回到艙內。
   - 門口的量子膜可以穿過時（比較器 15）走出去，就到了另一個宇宙。通道開約 60 秒。
   - 通道打開時，聊天欄會先告訴你門外是什麼，例如「門外預報：有岩漿，不要直接走出去。」。
   - 不想去了，在選門之前喝牛奶，全隊會一起回到原艙。
7. **回家或繼續**：
   - 投影艙第一次出現時，會把出發那座艙外圍的紅石電路一起帶過去，通常到了就有電；沒有的話，在控制器旁自己接。
   - 全員喝藥、進投影艙、關門。走廊右邊第一扇青色的門是回家門，點它，再穿過膜，就回到原艙。
   - 點其他門，就前往下一個宇宙。
8. **查看狀態**：主手拿望遠鏡、不蹲下右鍵控制器，或看著控制器輸入 `/quantumchamber status`。聊天欄會列出這座艙能不能出發、為什麼、下一步該做什麼。
9. **探險紀錄**：輸入 `/quantumchamber journal`，看自己去過哪些宇宙、各是哪一種地形，例如「U-7（螺旋）「礦坑世界」：到過 2 次…」。
   - 取名：`/quantumchamber journal name U-7 礦坑世界`。
   - 回到去過的宇宙：點那一列的「[指定]」，再由你關門出發，走廊左邊第一扇門會變成金色，通往那裡。你用的那座艙要先到過那個宇宙。

## 支援平台

- 存檔要放在 Windows 的本機 NTFS 磁碟，或 Linux、macOS 的本機檔案系統。網路磁碟與 FAT、exFAT 不能出發。
- Linux 在 x86_64 與 aarch64 都實際驗過；macOS 沒有實際執行過。
- 單人與專用伺服器都能用。
- 客戶端加裝 Sodium 0.6.13、Iris 1.8.8 與 Complementary Reimagined r5.9.3 光影，實測正常。

路徑上有連結、用 Docker 或雲端同步資料夾時，見手冊的[存檔要放在哪裡](docs/player-guide.md#存檔要放在哪裡)。

## 出發前要知道

- **到達點不保證安全。** 你會到目的宇宙的同一個座標，可能在空中、水裡或地底。先看聊天欄的門外預報；它只提醒，不會替你換地方。水和岩漿會沖掉投影艙外圍的拉桿、紅石粉這類電路，沒電就不能出發；紅石方塊沖不掉。
- **投影艙第一次出現時會蓋掉那裡的方塊，站在裡面的玩家會死**，創造模式也一樣，沒有預警。在平行宇宙裡，不要停在任何一座量子艙的同一個座標上。
- **出門之後，原艙要一直有電、已啟用、結構完整。** 否則投影艙不能出發，也就回不了家。
- **穿過膜之前，不要點艙門或控制器**，那會結束這一趟。
- 新的宇宙是重新生成的地形，不是原本世界的複製。有六種，機會相等：普通、和出發的世界相同、普通與巨大化互換、巨大生態域、螺旋、淹水。
  - 淹水的宇宙幾乎整片是海，出口多半在水下，先準備好水下呼吸。那裡的沉船與海底廢墟，箱子裡可能有回響碎片。
- **你的主世界要是普通、巨大化或巨大生態域，才開得出新的宇宙。**
  - 加裝地形模組也可以。Terralith、Biomes O' Plenty、Tectonic 在 1.21.1 測過。前兩者的生態域在新的宇宙也會出現；Tectonic 只影響普通、螺旋與淹水的宇宙。
  - **地形模組最好在開新存檔時就決定。** 中途加裝或移除，去過的宇宙還是進得去，但新走到的地方會照新的規則生成，和走過的地方可能接不起來。更換前先備份。
  - 超平坦、單一生態域，或資料包把生態域清單直接寫進維度設定的世界不行。出發前就會擋下並說明，用望遠鏡看控制器也看得到。細節見手冊的[新的宇宙](docs/player-guide.md#新的宇宙)。
- 平行宇宙只有主世界，地獄與終界和原本的世界共用；時間與天氣也共用。
- 在平行宇宙死亡、沒有設重生點時，會在同一個宇宙重生，不會回原本的主世界。
- 隊友離線或停在死亡畫面時，這趟最多等他 5 分鐘。
- 選好門之後離開世界或重開伺服器，沒有人穿過的旅程會自動接著做。
- 任何玩家都能停用別人的艙，也能挖走沒通電、沒在使用的艙。多人伺服器請看手冊的[權限](docs/player-guide.md#權限)。

看到不懂的提示，查手冊的[被拒的提示與處理](docs/player-guide.md#被拒的提示與處理)。遇到問題請到 [GitHub Issues](https://github.com/Ben513242/QuantumChamber/issues) 回報，並附上伺服器 log。

## 管理員設定

### 和 C2ME 一起裝

C2ME 的預設設定會換掉遊戲的存檔方式，模組沒辦法確認旅程已經寫進磁碟，旅程就收不了尾。所以偵測到時不讓出發，畫面下方會寫「有模組（例如 C2ME）換掉了存檔方式，旅程會卡住，所以不能出發。解法寫在 README。」。

**解法：**

1. 關閉遊戲或伺服器。
2. 打開 `config/c2me.toml`，把 `[ioSystem]` 裡的 `replaceImpl` 改成 `false`。
3. 重開。

單人遊戲改自己的，多人遊戲改伺服器上的。C2ME 的其他功能照常。已經卡住的旅程，改好重開之後會自己接著走完。

- 實測的版本是 C2ME 0.4.0-alpha.0.30（Minecraft 1.21.1）。其他拿掉原版存檔元件的模組，也會被擋下。
- Lithium、FerriteCore、ModernFix、Krypton 一起裝都正常，不用改設定（1.21.1 實測）。

### 限制平行宇宙的數量

每多一個宇宙，就多占一份硬碟與記憶體。遊戲規則 `quantumchamberMaxUniverses` 限制這個存檔最多有幾個平行宇宙，預設 0 是不限制。

- 例：`/gamerule quantumchamberMaxUniverses 20`，立即生效，在哪個世界下指令都一樣。建立世界時也能在「遊戲規則」畫面設定。
- 達到上限後，走廊上原本通往新宇宙的門改成通往已去過的宇宙；沒有可去的宇宙時留在原地，聊天欄會寫「平行宇宙已達上限，目前沒有別的宇宙可去。」。
- 已經出現的新宇宙門照樣有效，所以總數可能略超過上限，每一隊最多多 1 個。
- 調低上限不會刪除任何宇宙；建立失敗而停用的宇宙不算。移除模組後再存檔，這個設定會消失。

### 世界邊界

走廊的世界跟著主世界的邊界，走廊只會用邊界內的位置。以 0,0 為中心時：

- 半徑 3,000 格以上不影響；更小時，能同時進走廊的隊伍變少。
- 朝北或朝南的艙約 2,010 格以下、朝東或朝西的艙約 2,770 格以下，連一份走廊都放不下，不能出發，會看到「世界邊界太小，放不下量子走廊，請找管理員。」。
- 剛好只放得下一份時，出發會成功，但往前走不會延伸。想回來就喝牛奶，或等藥效結束。

### 開服被擋下：宇宙資料夾裡有多出來的東西

開服時會檢查存檔的 `dimensions/quantumchamber/universe/`：

- `desktop.ini`、`.DS_Store`、壓縮檔、空資料夾這類沒有世界資料的東西，只記一則 WARN，照常開服，模組不會動它們。
- 名稱含宇宙 ID 但沒有登記的資料夾、裡面有世界資料的資料夾、連結，以及讀不到或看不完的東西，會擋住開服。訊息會寫出是哪一個，移走它就能開。

### 旅程紀錄停止寫入

看到「旅程紀錄已停止寫入，要重開伺服器才會恢復，請找管理員。」時，先看伺服器 log 的 ERROR，多半是磁碟滿或檔案被鎖。排除之後重開伺服器。開服時就讀不到紀錄檔的話，伺服器不會啟動，要先修復或移走損壞的檔案。

### 其他

- 領地保護模組可以擋住別人拆控制器。創造模式的拆除在開始挖時就完成，保護模組要有擋「開始挖」才擋得到。
- 平行宇宙裡的 `/forceload` 重開之後仍然有效；`server.properties` 的 `spawn-monsters=false` 對平行宇宙也有效。
- 線上備份、永久封存的解除方法與權限，見手冊的[給管理員](docs/player-guide.md#給管理員)。

## 其他文件

- [玩家手冊](docs/player-guide.md)：完整規則、提示一覽、降版與已知限制
- [更新紀錄](CHANGELOG.md)
- [開發說明](docs/development.md)：自己建置、執行與測試
- [舊版 README](docs/archive/README-through-v1-7-0.md)：1.7.0 為止的全文，含開發過程的紀錄

## 授權

MIT，見 [LICENSE](LICENSE)。螺旋宇宙的做法參考 [spiral-worlds](https://github.com/oskar2517/spiral-worlds)（MIT 授權）。
