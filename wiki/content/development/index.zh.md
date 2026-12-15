---
title: '發展'
---

## 來源佈局

- `common/`: 共享 Minecraft 1.21.1 遊戲玩法、模型、效果和 JUnit 測試。
- `fabric/`: Fabric 1.21.1 註冊和渲染/network 鉤子。
- `neoforge/`: NeoForge 1.21.1 註冊和渲染/network 鉤子。
- `fabric-1.20.1/`：獨立Java 17 Fabric 連接埠及其檢查。
- `forge-1.20.1/`：獨立Java 17 Forge 連接埠及其檢查。
- `ports/mc-26.3/`：單獨的Java 25 Fabric/NeoForge 建構；看見他們的 README/status. Fabric/NeoForge 1.21.11 住在 `ports/mc-1.21.11/` 並使用相同的規範公共來源。
- `tools/`：僅可選開發 QA。它沒有被打包成 God Wand。

這 1.20.1 專案仍然是單獨的 Gradle 構建，因為它們的 Java/Minecraft/loader APIs 不同。他們透過嚴格的版本適配器使用規範的公共來源；不要編輯複製的實作。請參閱[共享來源所有權](/development/shared-sources)。 AtomicPortParityTest 在規範化所需的箝位後檢查匹配的編排、幾何和著色器來源 API 不同之處。

## 建置要求

安裝 JDK 17、21 和 25。 Gradle 9.8.2 和織布機 1.19.3 繼續運行 JDK 25；已簽入的 `gradle/gradle-daemon-jvm.properties` 文件會自動選擇它。 A 使用 Java 17 或 21 的 shell 仍然可以啟動包裝器。產生的 mod jar 繼續針對 Java 17 / 21 / 25 Minecraft 1.20.1 / 1.21.1 / 26.3 分別。 Forge 1.20.1 保留其 Gradle 8.8 建立在 JDK 17.

跑步 `./gradlew -q javaToolchains` 檢查檢測到的 JDKs。如果安裝了 JDK 缺少，將其絕對路徑添加到您自己的 `~/.gradle/gradle.properties` （視窗： `%USERPROFILE%\.gradle\gradle.properties`）， 例如：

```properties
org.gradle.java.installations.paths=C:/Java/jdk-17,C:/Java/jdk-21,C:/Java/jdk-25
```

使用您的實際安裝目錄。將機器路徑保留在儲存庫檔案之外。不 JDK 需要下載服務或付費建置服務；遺失的 JDKs 必須在本地安裝。

## 來自根目錄的命令

```powershell
.\gradlew.bat build                  # 1.21.1 common tests and both loaders
.\gradlew.bat :common:test          # shared JUnit suite
.\gradlew.bat buildFabric1201       # standalone Fabric 1.20.1
.\gradlew.bat buildForge1201        # standalone Forge 1.20.1
.\gradlew.bat build263              # standalone 26.3 Fabric and NeoForge
.\gradlew.bat build12111            # standalone 1.21.11 Fabric and NeoForge
.\gradlew.bat buildAll              # all ten builds and their checks
.\gradlew.bat releaseJars           # all ten builds plus build/release/*.jar
.\gradlew.bat :fabric:runClient     # ordinary manual Fabric 1.21.1 game
```

在 Linux 上/macOS 使用 `./gradlew`。添加 `--offline` 當依賴/toolchains 被緩存。連接埠任務將該設定傳遞給其子包裝器。這些任務僅啟動控制台建置過程；他們不發射 Minecraft。

以 -dev 結尾的開發版本收集建置中的 jar/preview/<version>/ 而不是構建/release/, 因此預覽與發布的 jar 保持分開。

根 `clean` 清除根建置輸出。每個裝載機/standalone build 擁有自己的建置目錄。使用構建中收集的十個罐子/release 而不是留在其他地方的舊文件。

## QA 範圍

通用套件檢查地形恢復/config 安全性、模型幾何/buffers, 原子定時、相機數學、網格限制和連接埠奇偶校驗。 Fabric 1.20.1 verifyAtomic 和 Forge atomicSelfCheck 作為檢查的一部分運行。構建和模擬測試並不建立遊戲玩法， FPS、著色器包或多人遊戲相容性。

QA 遊戲探測器只會改變其明確命名的本地測試世界。運行普通 runClient 沒有用於手動測試的初始化腳本。切勿將探測器附加到個人世界。建造/unit 檢查不需要滑鼠或鍵盤的控制。
