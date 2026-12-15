---
title: '法術平衡設定'
---

編輯 `config/godwand-server.json`，然後重新啟動世界或伺服器。較舊的有效檔案會自動獲得這些選項，而不會遺失現有的選擇。伺服器設定決定傷害和冷卻時間； K 只會改變您自己的圖形和魔杖外觀。

## 冷卻時間

值以刻度為單位：**20 刻度 = 1 秒**。清單從充電等級 1 到最高充電等級。將條目設定為 0 表示無冷卻時間。現有的 cooldownMultiplier 仍然縮放每個值。

| 環境                     | 預設             | 適用於              |
| ------------------------ | ---------------- | ------------------- |
| spatialPathCooldownTicks | 20               | 路徑繼續/off        |
| singularityCooldownTicks | [60,120,200]     | Singularity 1-3 級  |
| earthDrillCooldownTicks  | [80,140,​​220,320] | Earth Drill 1-4 級  |
| stoneCannonCooldownTicks | [40,80,140,​​220]  | Stone Cannon 1-4 級 |
| supernovaCooldownTicks   | 900              | Supernova           |
| atomicCooldownTicks      | 1200             | 原子                |
| fugaCooldownTicks        | 1200             | Fuga                |
| gateCooldownTicks        | 1200             | Silent Gate         |

每個玩家的每種技能都有自己的冷卻時間。改變技能可以讓你施放另一個準備好的技能；更換魔杖不會重置計時器。技能輪分別顯示每個冷卻時間。 Singularity 在其冷卻期間仍然可以折疊。充電持續時間和電影時間保持不變。

升級時，與舊庫存冷卻時間完全匹配的值會收到新的預設值一次。自訂冷卻時間、所有傷害設定和未知模組包選項均保持不變。

＃＃ 損害

有些法術會重複擊中或隨著距離的增加而失去傷害。他們的設定會乘以現有的傷害，而不是用一個固定的數字來取代所有這些傷害。 **1 保持當前傷害，2 加倍，0 禁用。 ** 全域 damageMultiplier 之後應用一次。當你調整傷害時，物理和視覺強度不會改變。

| 環境                                | 預設      | 適用於                                                                     |
| ----------------------------------- | --------- | -------------------------------------------------------------------------- |
| singularityDamageMultipliers        | [1,1,1]   | 倒塌和掩埋損壞，1-3 級                                                     |
| earthDrillDamageMultipliers         | [1,1,1,1] |                                                                            |
| stoneCannonDamageMultipliers        | [1,1,1,1] | 直接和附近的爆炸傷害，等級 1–4                                             |
| supernovaDamageMultiplier           | 1         | 核心和爆炸傷害                                                             |
| supernovaInstantKillHealthThreshold | 50        | 具有此最大生命值或更少的敵人可以被徹底殺死；0 停用此規則                   |
| atomicDamage                        | 9999      | 距離衰減前原子中心損壞                                                     |
| atomicShockwaveDamage               | 15        | 每一次成功的外波攻擊                                                       |
| fugaDamage                          | 9999      | Fuga 主要爆炸傷害，按比例縮放 damageMultiplier                             |
| fugaShockwaveDamageMultiplier       | 0.08      | 衝擊波傷害倍數應用於 fugaDamage 和 damageMultiplier。設定 0 禁用衝擊波傷害 |
| fugaIgniteEntities                  | 真的      | 衝擊波是否會點燃目標                                                       |
| fugaShockwaveKnockback              | 真的      | 衝擊波是否推動目標                                                         |
| fugaSlowness                        | 真的      | 球體下方的目標是否減慢                                                     |

Silent Gate:

| 環境             | 預設   | 影響                                                                                   |
| ---------------- | ------ | -------------------------------------------------------------------------------------- |
| gateBeamDamage   | 80     | 每個光束，按比例縮放 damageMultiplier。殺傷光束的傷害是這個的 6 倍                     |
| gateTargetMode   | “敵對” | 「敵對」只攻擊怪物； 「all」也會攻擊動物和其他玩家（不是你的寵物，也不是有創意的玩家） |
| gateTargetRadius | 160    | 施法者周圍發現目標的方塊範圍 (8–256)                                                   |
| gateBarrageTicks | 400    | 指令後的彈幕長度（60–600；20 個刻度 = 1 秒）                                           |
| gateWaitTicks    | 139    | 打開的大門等待你的命令多長時間才會自行開火（40–1200；139 = 6.95 s，音樂的長度）        |
| gateSkyCircles   | 220    | 發射小圓圈的數量（8-256）；在慢速計算機上越少越好                                      |

Fuga 遊戲效果的上限為 fugaTerrainRadius 衝擊柱周圍。這些設定控制遊戲玩法，同時 VFX 保持可用。參見[地形配置](/server/terrain) 為了完全無害 Fuga 預設。

Spatial Path 沒有單獨的法術傷害需要調整。它的護盾保持正常的彈體行為。

減少 Supernova 對所有敵人造成傷害，降低其乘數 ** 並設置 supernovaInstantKillHealthThreshold 到 0**。將其乘數設為 0 也會停用即時殺戮。

範例：這使得等級 1 Singularity 無害，等級 2/3 一半傷害，並給予 Earth Drill 增加冷卻時間：

```json
{
  "singularityDamageMultipliers": [0, 0.5, 0.5],
  "earthDrillCooldownTicks": [20, 40, 60, 80],
  "supernovaDamageMultiplier": 0.5,
  "supernovaInstantKillHealthThreshold": 0
}
```

將這些密鑰合併到您的文件中；不要替換您的其他設定。缺失的清單條目保留其預設值。無效清單長度已修正；傷害乘數限制為 0-1000，冷卻時間限制為 0-72000 刻度，非有限值會回退到預設值。現有的地形選項保持獨立。

魔杖在完全攻擊蓄力時會造成 **5 點攻擊傷害**（不包括護甲、結界和其他修飾符）。三種外觀都有相同的傷害。外觀選單保持裝飾性，因此選擇不同的外觀不能改變伺服器戰鬥規則。

## 支援的版本

這些設定由所有十個支援的共享 1.4.0 建構： Fabric/NeoForge 1.21.1, Fabric/Forge 1.20.1, Fabric/NeoForge 1.21.11, Fabric/NeoForge 26.1.2 和 Fabric/NeoForge 26.3。見根 README 用於發布矩陣和文檔/SHARED_SOURCES.md 對於源所有權。

自動檢查涵蓋配置遷移、缺失/invalid 分層陣列、全域和分層縮放、零損壞/cooldown, 最小正冷卻時間、五點傷害的近戰屬性和傷害/cooldown
