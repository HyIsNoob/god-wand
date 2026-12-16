---
title: '地形配置'
---

將下列選項合併至 `config/godwand-server.json`，然後重新啟動世界或伺服器。`K` 會開啟客戶端圖形設定選單；伺服器地形選項儲存在 JSON 檔案中。多人遊戲中的這些數值由伺服器控制。

| 技能           | 環境                     | false 時的效果                                                                                                                          |
| -------------- | ------------------------ | --------------------------------------------------------------------------------------------------------------------------------------- |
| 1/2            | 現有空間修復             | 保留現有的臨時流離失所/restoration 行為                                                                                                 |
| 3 Earth Drill  | earthDrillBlockLift      | 沒有從世界收集任何方塊                                                                                                                  |
| 3 Earth Drill  | earthDrillTerrainDamage  | 無永久鑽坑/lava 或放置拋擲塊；解除的原件已恢復                                                                                          |
| 4 Supernova    | supernovaBlockLift       | 沒有地形剝落到核心                                                                                                                      |
| 4 Supernova    | supernovaTerrainDamage   | 爆炸不會留下彈坑；任何剝落的原件在爆炸時都會恢復                                                                                        |
| 5 Stone Cannon | stoneCannonTerrainDamage | 彈丸衝擊不會挖入物塊                                                                                                                    |
| 6 原子         | atomicTerrainDamage      | 無需移除方塊；損壞和電影仍然存在                                                                                                        |
| 7 Fuga         | fugaTerrainDamage        | 停用火山口、岩柱和地面焦痕。實體傷害和過場動畫仍可使用。`fugaTerrainRadius`（預設 48，最大 64）會限制撞擊柱周圍所有有害遊戲效果的範圍。 |
| 8 Silent Gate  | gateTerrainDamage        | 橫樑不再挖出彈坑。 gateCraterRadius （預設 3、0–6）開啟時設定凹坑大小。損壞和電影效果仍然存在                                           |

在 1.4.4 中，`fugaTerrainRadius` 是方塊變更、實體傷害、衝擊波和緩速效果距離撞擊柱的最大水平範圍。設為 23 時，這些效果會限制在該半徑內；設為 0 則會停用它們。彈體落地前仍可飛行最多 160 格。過場動畫中的熱浪與擴張光環維持原有視覺尺寸。Fuga 不再放置可能越界蔓延的原版火焰方塊。

對於多人伺服器，編輯伺服器安裝的配置/godwand-server.json 並重新啟動伺服器。每個客戶端的文件控制著自己的單人遊戲世界。 fugaTerrainDamage= false 停用 Fuga的塊變化。實體損壞和燃燒是使用以下選項獨立配置的。

| 環境                          | 預設 | 影響                                                                           |
| ----------------------------- | ---- | ------------------------------------------------------------------------------ |
| fugaDamage                    | 9999 | 主要爆炸傷害，按比例縮放 damageMultiplier。設定 0 禁用直接傷害                 |
| fugaShockwaveDamageMultiplier | 0.08 | 衝擊波傷害等於 fugaDamage 乘以該值乘以 damageMultiplier。設定 0 禁用衝擊波傷害 |
| fugaIgniteEntities            | 真的 | 設定 false 停止 Fuga 從設定目標開始                                            |
| fugaShockwaveKnockback        | 真的 | 設定 false 以停用衝擊波的推動                                                  |
| fugaSlowness                  | 真的 | 設定 false 以禁用下落球體下的緩慢                                              |

對於完全無害的電影，請將這些金鑰合併到伺服器組態中並重新啟動伺服器。

```json
{
  "fugaTerrainDamage": false,
  "fugaDamage": 0,
  "fugaShockwaveDamageMultiplier": 0,
  "fugaIgniteEntities": false,
  "fugaShockwaveKnockback": false,
  "fugaSlowness": false
}
```

預設值保持不變，以保留現有的破壞性法術風格。設定 lift=false 並且 terrainDamage= false 表示沒有技能 3 的純實體傷害/4 地形運動。設定 lift=true 並且 terrainDamage=false 表示可逆塊效應。對於原始破壞性行為，將兩者設為 true。 Lift=false 且 Damage=true 仍允許爆炸/crater 摧毀方塊。

在 1.3.5，原子目標地形低於施法原點 16 個方塊，在加深較低地面之前平整較高地形。當光柱開始縮回時清除停止；昂貴的塊或卸載的塊可能會留下未完成的深度。可見光束仍延伸到原點下方 30 個方塊。環境 atomicTerrainDamage=false 仍然會阻止其所有區塊移除。原子 1.3.2 清除所有可去除的液體，包括來源/flowing 水和熔岩、水下植物和浸水的方塊。在 1.3.3, atomicTerrainRadius 是直接最大半徑（預設 98 塊），由可見的擴展柱限制。隨著樑的擴展，柱子按圓形距離順序變得合格；然後優先考慮較高地形的移除。現有的配置值、視覺效果和實體損壞保持不變。容器和其他可移動塊實體被破壞。施法者基座、牢不可破的方塊和活躍的空間法術位置仍然存在 受保護。已卸載的區塊將被跳過。火山口外的流體仍可自然流回火山口內。

預設：預設/preserve-terrain.json 禁用地形移動 3/4 並永久毀損 3/4/5/6/7. 預設/reversible-block-effects.json 保留3人的臨時電梯/4 同時禁用永久破壞 3/4/5/6/7. 合併這些鍵而不是替換自訂損壞/cooldown 設定.

可逆升降機暫時移除真實方塊並恢復原始狀態/NBT 使用現有的持久空間日誌，包括成對的門/plants/beds. 對於不需要臨時區塊移動的建置區域，也可以停用提升選項。其他模組的聲明/protection 系統尚未針對此變更進行測試。

## 配置升級

啟動時，有效的舊客戶端/server JSON 文件會自動獲得任何缺少的選項。保留現有值和未知鍵；完整的文件保持不變。升級在取代原始檔案之前會寫入臨時檔案。新引入的選項使用其記錄的預設值，包括預設啟用的地形破壞。

## 無效配置和恢復衝突

不可讀取或格式錯誤的 godwand-server.json 現在會停止啟動，而不是啟用破壞性預設值。現有文件被保留；重新啟動之前更正它。遺失的檔案仍使用記錄的預設值建立。

如果臨時咒語的原始位置包含新放置的衝突區塊或容器，則 mod 會保留其保存的原始位置，而不是覆蓋該位置。清除阻礙位置以允許恢復。現有的橋接目標將被保留，直到源可以協調為止。

地形規劃和有界伺服器切片在[地形架構](/development/terrain-architecture)。即使仍然存在一些地形，原子也會在其柱開始縮小之前停止清除。大型或昂貴的演員可能會留下較小的隕石坑，因此過場動畫之後地形移除不會繼續；視覺密度不變。
