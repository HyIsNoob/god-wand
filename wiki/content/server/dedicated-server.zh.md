---
title: 'God Wand 專用伺服器'
---

安裝配套的 Minecraft/loader God Wand JAR 在伺服器和每個客戶端上。 Fabric 伺服器和客戶端還需要 Fabric API。客戶端圖形設定和外部著色器包保留在客戶端上。不要安裝多個載入器/version JARs 一起。將伺服器和客戶端更新為 1.3.3 一起：每個技能的冷卻時間使用新的伺服器到客戶端訊息。

God Wand 伺服器設定在配置中/godwand-server.json; 客戶端選項在配置中/godwand-client.json 和 K 螢幕.重新啟動世界/server 更改伺服器配置後。

## QA 於 2026-10-27

Fabric/NeoForge 1.21.1 和 Fabric/Forge 1.20.1 每個從整合開發源啟動一個專用伺服器，加載 God Wand 1.3.0，產生一個孤立的 QA RCON list 命令，運行額外的報價並儲存/stopped 乾淨地。沒有發生僅客戶端類別載入阻止程式。日誌：建構/dedicated-qa/<flavor>/launch.log 並檢查日誌。測試伺服器被限制為環回並被停止。

這 QA 初始化腳本是工具/dedicated-qa.gradle. 當地車站/check 助手是工具/dedicated_qa_stop.py. 這些是開發工具，不包含在發布範圍內 JARs。 Forge 伺服器 QA 跳過 downloadAssets 因為伺服器不需要客戶端紋理/audio. 第一個 NeoForge run 需要在離線啟動之前下載其伺服器端 Netty 依賴項。

這驗證了專用啟動/ticking/shutdown 在開發環境中。實際客戶端加入、同時原子轉換、發布 JAR 生產引導程式以及與其他伺服器模組的相容性仍然需要多人測試。

## 原子焦點修復

跳過狀態現在的範圍僅限於活動演員並由下一個本地演員重置 CHARGE 包。失去焦點或打開螢幕會暫停電影攝影機，而不是設定阻止以後演員的未來時間戳。如果投影仍處於活動狀態，關閉螢幕即可恢復相機。 Esc/F5 仍然只跳過當前的電影。 A 回歸包括焦點遺失、暫停畫面、恢復以及跳過後立即新的演員。

在專用伺服器上，Alt-Tab 不會暫停伺服器時間：當客戶端離開時，演員表可以提前或完成。

## 比較相機和環境氣體

比較相同的 JAR 修訂， K 選項（特別是後著色器和動態 FOV), FOV，渲染距离和加载地形。原子體積環境氣體需要 mod 的 Post Shaders 選項，但不需要外部 Iris/Oculus 著色器包。相機距離受到有效渲染距離、區塊可用性和地形障礙的限制。來源奇偶校驗測試涵蓋共享相機、編排、幾何和著色器資源；跨載入器的像素相同的輸出/shaderpacks 尚未成立。
