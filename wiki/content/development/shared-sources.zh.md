---
title: '一個來源，十個構建'
---

## 正常發育

/configuration, 模型、選單、效果和資產 `common/src/main/`。在那裡添加一個新的通用 Java 類別或資產：所有十個版本都會自動接收它。規範發行版僅 `gradle.properties` 在儲存庫根目錄下。

從根運行：

```powershell
.\gradlew.bat releaseJars
```

這會產生版本適配器、運行測試和構建 Fabric/NeoForge 1.21.1, Fabric/Forge 1.20.1 和 Fabric/NeoForge 26.3。安裝 JDK 17、21 和 25。簽入的守護程式標準選擇 Java 25 來執行 Gradle，即使包裝器從 Java 17 或 21 啟動。編譯的遊戲目標仍保留 Java 17 1.20.1, Java 21 為 1.21.1 和 Java 25 的 26.3。添加 `--offline` 當依賴項被緩存時。不 Minecraft 實例已啟動。不 JAR 發佈到 GitHub。

事實的來源不是生成的副本。 `build/shared/<profile>/src/main/` 是一次性建置輸出。不要提交或維護該輸出。舊的重複的公共文件已從每個連接埠的 `src/main/`。

## 哪些內容是特定於版本的

| 地點                                                                                                         | 責任                                                          |
| ------------------------------------------------------------------------------------------------------------ | ------------------------------------------------------------- |
| `common/src/main/`                                                                                           | 遊戲玩法和普通技能/UI/VFX 對每個目標進行一次編輯              |
| `compat/profiles/fabric-1.20.1/`                                                                             | 爪哇17/1.20.1 API 和 Fabric-特定的適配器帥哥                  |
| `compat/profiles/forge-1.20.1/`                                                                              | 爪哇17/1.20.1 API 和 Forge-特定的適配器帥哥                   |
| `compat/profiles/mc-1.21.11/`                                                                                | Java 21 渲染、持久化與載入器 API 適配器用於 Minecraft 1.21.11 |
| `compat/profiles/mc-26.3/`                                                                                   | Java 25 原生渲染、項目/screen/input, 註冊和損壞 API 帥哥      |
| `fabric/`, `neoforge/`, `fabric-1.20.1/src/main/`, `forge-1.20.1/src/main/`                                  | 裝載機註冊/network 入口點和元數據                             |
| `ports/mc-1.21.11/common/src/main/`                                                                          | 本國的 1.21.11 GPU、渲染狀態、後製效果和 mixin API 橋樑       |
| `ports/mc-26.3/common/src/main/`                                                                             | 沒有規範的純原生橋樑和混入 1.21.1 對方                        |
| `ports/mc-1.21.11/fabric/`, `ports/mc-1.21.11/neoforge/`, `ports/mc-26.3/fabric/`, `ports/mc-26.3/neoforge/` | 本機載入程式生命週期、渲染事件、網路、存取規則和元數據        |
| 每個版本 `src/test/`                                                                                         | 對此進行測試 Minecraft API;根通用測試仍然是主要行為套件       |

適配器是顯式的 JSON 前/after 帥哥。建構拒絕缺失/ambiguous 錨點、共用 Java 排除項或本機檔案隱藏規範來源。他們永遠不會默默地退回到舊的端口代碼。錯誤給出了需要注意的配置文件和文件。常見的行為變化不應記錄為適配器差異。

大多數常規更改只需要規範文件。 A 新的 Minecraft API 呼叫或渲染生命週期變更可能需要進行小型適配器編輯。添加技能仍然需要註冊任何真正的新有效負載/entity/render 輸入每個載入程式現有的註冊掛鉤；不要為每個版本單獨實作技能演算法。 A 跨單一下載 Minecraft versions 是一個單獨的打包選擇，對於此共享來源建置來說不是必需的。

Minecraft 26.3 渲染有兩個原生合約： Fabric 程式 GPU 上傳/fences 運行於 `LevelRenderEvents.END_MAIN`，在原版關閉其主渲染通道後； NeoForge 用途 `AfterLevel`。原生物品圖層仍然適用原版 `-0.5` 原點偏移，所以規範渲染器的 `+0.5` 補償必須保留。本機模型原點迴歸測試針對雙手和庫存視圖執行完整的提取頂點路徑。

## 更新 API 適配器

這 26.3 GPU 橋樑用途 RenderPearl的索引繪製順序：索引計數、實例計數、第一個索引、頂點偏移、第一個實例。它的命令提交測試通過檢查真實提取的四邊形 `flush`;僅幾何測試無法偵測空 GPU 畫。

當衝突確實存在時，檢查指定的 `compat/profiles/<profile>/<java-or-resources>/<path>.json`。更新一下它的小 `before`/`after` 當前規範代碼的帥哥。保留共享演算法並將差異限制在 API 邊界。

對於較大的適配器編輯，請在其生成的路徑中建立更新的所需文件，然後明確捕獲該文件（Python 3 是可選的維護者工具，正常建置不需要）：

```powershell
python tools/capture-compat.py mc-26.3 java/net/godwand/skill/AtomicCrater.java
.\gradlew.bat releaseJars
```

檢查 JSON diff 之前接受它。不要重新產生每個適配器來隱藏遊戲衝突。 `manifest.json` 記錄本機資源排除及遺留資源 `recipe`/`advancement` 目錄重命名。

A 成功的聚合建置證明生成，Java/API 十個目標的編譯、自動化測試和打包。它並不能證明著色器包下的視覺平等， FPS，所有 Boss-mod 內部結構或多人遊戲行為。 Fabric 和 NeoForge 1.21.11 和 26.1.2 都包括在內。
