# 開發說明

給要自己建置或修改 QuantumChamber 的人。玩家請看 [README](../README.md) 與[玩家手冊](player-guide.md)。

## 編譯基準

| 項目 | 版本 |
| --- | --- |
| Minecraft | 1.21（同一個 JAR 也支援 1.21.1） |
| Java | 21 |
| Gradle Wrapper | 8.8 |
| Fabric Loom | 1.7.4 |
| Fabric Loader | 0.17.2 |
| Fabric API | 0.102.0+1.21 |
| Yarn | 1.21+build.9 |

## 建置與啟動

先安裝 Java 21。一律用專案附的 Gradle Wrapper，不要用全域安裝的 Gradle。

Windows PowerShell：

```powershell
.\gradlew.bat clean build
.\gradlew.bat runClient
.\gradlew.bat runServer
.\gradlew.bat runGameTest
```

Linux 與 macOS 改用 `./gradlew`。

- `clean build` 會跑 JUnit，但不包含 GameTest，要另外跑 `runGameTest`。
- `runClient` 用 `run/client-base`，`runServer` 用 `run/server`，`runGameTest` 用 `run/gametest`（報告在 `build/gametest-results.xml`）。
- 第一次開伺服器，要自己在 `run/server/eula.txt` 接受 Minecraft EULA。
- 開 `runServer` 之前，先看 `run/server/server.properties` 的 `level-name`：新版會改寫舊世界的資料，不要開到要保留的世界。
- 以 1.21.1 執行：任何 Gradle 工作後面加 `-Pminecraft_version=1.21.1 -Pyarn_mappings=1.21.1+build.3 -Pfabric_version=0.116.19+1.21.1`。

Windows 也可以直接雙擊 [start-client.bat](../start-client.bat) 開啟開發客戶端。`start-client.bat light` 會加上手持火把照明（LambDynamicLights），用另一個資料夾 `run/client-light`；兩邊的存檔不共用，要搬世界請先退出遊戲、自己備份再複製。

程式改過之後，已經開著的客戶端不會跟著更新，要存檔退出再重開。

## 測試

- 測試與驗證腳本的用法：[scripts/verification/README.md](../scripts/verification/README.md)。
- 開發規則與常用指令：[AGENTS.md](../AGENTS.md)。
- 和其他模組的接點與實測範圍：[相容性說明](implementation-notes/compatibility.md)。

## 設計與紀錄

- [設計規格](superpowers/specs/)與[實作計畫](superpowers/plans/)
- [實作紀錄](implementation-notes/)與[人工驗收](manual-acceptance/)
- [最初的整體設計](quantum_superposition_chamber_design.md)
- [量子艙穿梭拓樸分析](量子艙穿梭拓樸分析.html)（用瀏覽器開啟）
- [封存](archive/)：1.7.0 為止的 README 全文，裡面有各階段的開發狀態與完整的文件清單
