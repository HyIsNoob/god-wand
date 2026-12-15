---
title: 'Boss 傷害相容性 — 1.3.3'
---

共享傷害路徑適用於所有十個受支持的目標，包括 Fabric/NeoForge 1.21.11, 26.1.2 和 26.3。 Fuga 使用相同的路徑。 Boss-mod 遊戲測試 Fuga 仍然懸而未決。

## 變化

Singularity, Earth Drill, Supernova, Stone Cannon 和原子對非玩家活體目標使用相同的伺服器端法術傷害路線。 Spatial Path 沒有傷害階段並且保持不變。配置的傷害、電荷水平縮放、全域乘數和現有的攻擊時機保持不變；零傷害不會觸發 Boss 擊中回調。

傷害類型繞過護甲、抗性/enchantment 許多改裝老闆使用的減少和無敵之門。它不會繞過原版命中冷卻時間。玩家目標保留原來的傷害源和保護路徑。未新增通用實體刪除或強制健康覆蓋。

Cataclysm記錄在案的老闆會傷害代碼，否則會限制損害並拒絕或削弱遠程攻擊。它的旁路無懈可擊路徑接受此來源； the optional regeneration/hurt-time 包括標籤。這些是基於標籤的集成，不是必需的 Cataclysm 依賴性。主爆炸環和原子壓力環都使用共享的損壞路徑。

末影龍的傷害會穿過它的頭部 API。 Atomic 僅在損壞呼叫成功後才記錄目標，從而允許在列仍到達目標時重試被拒絕的命中。

Desert Behemoths' 蠕蟲片段是實體子類別而不是 LivingEntity。區域損壞階段現在還可以找到這些部件，解決控制器並避免在單一區域命中中透過不同部件多次損壞同一個蠕蟲。可選公共 blastHit(int) 和遺產 blastHit() APIs 保留mod自己的撤退/drop 邏輯而不需要其 JAR 在啟動時。在 Sandworm 1.1.1， 這 API 計算爆炸而不是消耗普通 HP：9999點傷害的法術並不意味著可以從該指示物中減去9999點，而且它很脆弱/retreat 階段仍在控制之中。

## 證據和限制

- 檢查已安裝的 Cataclysm 1.21.1-3.33 JAR 並發表 Cataclysm 老闆來源。
- 已檢查安裝 Sandworm 1.1.1 公共方法和發布的控制器/segment 來源。
- 測試涵蓋配置損壞/attacker 歸因、繞過標籤、玩家來源保存、拒絕原子命中、龍部分路由、可選蠕蟲 APIs，每區域蠕蟲重複資料刪除，零/invalid 損壞和打包註冊表/tag 平價。
- 下載作者出版的 Wither Storm 1.20.1-4.2.1 參考 JAR 僅供分析。它的主要實體和分段傷害方法都明確地將旁路無敵傷害轉發到普通階段門之前的正常超類傷害路徑。確認了針對本地的混淆標籤名稱 1.20.1 映射。新的法術類型提供了該標籤。版主已刪除 JAR 版本未知，沒有真實的 Wither Storm 遊戲玩法/regeneration 測試已運行；這並不是承諾立即消滅每個階段或私人衛生系統。
- 建置和單元檢查並不能建立真正的遊戲相容性。在聲稱這些組合經過驗證之前，需要使用特定 boss-mod 版本進行所有者測試。

檢查來源： https://github.com/lender544/new1.20.1 , https://github.com/frozenhamburgers/desert-behemoths-sandworms 和官方 https://modrinth.com/mod/crackers-wither-storm-mod 4.2.1 發布。第三方來源用於 API 僅供分析；沒有捆綁第三方實現 God Wand。
