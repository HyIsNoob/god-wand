---
title: '伺服器設定'
---

[開啟配置產生器](/server/config-builder)。

在伺服器上，位於伺服器的 `config/` 資料夾;在單人遊戲中，在遊戲中 `config/` 資料夾（重新開啟單人遊戲世界會進行編輯）。現有文件自動接收新金鑰，同時保留自訂值。

## 一般（5 個按鍵）

- `cooldownDefaultsVersion`: 預設 `4`， 範圍 `int` - 內部遷移版本標誌。
- `cooldownMultiplier`: 預設 `1.0`， 範圍 `0.1` 到 `10.0` - 立即加倍每個技能的冷卻時間。
- `damageMultiplier`: 預設 `1.0`， 範圍 `0.0` 到 `100.0`
- `dimensionBlacklist`: 預設 `[]`， 範圍 `String[]` - 方面 IDs 無法使用魔杖的地方。
- `disabledSkills`: 預設 `[]`， 範圍 `String[]` （技能 IDs: `spatial_path`, `singularity`, `earth_drill`, `supernova`, `stone_cannon`, `atomic`, `fuga`, `silent_gate`, `purple`, `block_dominion`, `sword_rain`, `ice_domain`, `crimson_shrine`、`enuma_elish`、`ki` `"I am Atomic"`, `"Block Dominion"`, `"Sword Rain"`, `"Ice Domain"`，不區分大小寫）- 在伺服器範圍內關閉特定技能（僅在伺服器配置中，不在 K 菜單），例如 `["fuga", "atomic"]` 或者 `["Ice Domain"]`。如果名稱拼字錯誤，則會在伺服器日誌中發出警告。已停用的技能在技能輪中隱藏，無法選擇或施展，並在伺服器上顯示該技能已關閉的通知。目前設定為停用技能的魔杖會自動切換為啟用的技能（管理員鎖定的魔杖保持鎖定狀態）。列出所有 15 種技能將被忽略，因此魔杖永遠不會變得無法使用。

## 地形與安全（4 個按鍵）

- `terrainDamage`: 預設 `true`， 範圍 `boolean` - 主开关。什麼時候 `false` Earth Drill/Supernova 塊式升降機和 Singularity 塊拉動），以及 Block Dominion 進入安全模式（召喚臨時方塊而不破壞或佔用世界方塊）。 Spatial Path的自動恢復路徑仍然有效。什麼時候 `true`，每個技能自己的開關決定。
- `protectTeammates` (`true`) — 選擇目標與造成直接傷害時會略過 Minecraft `/team` 和 FTB Teams 的隊友。隊友腳下的地形仍可能被破壞。關閉後仍遵守 PvP 與原版友軍傷害設定。 `/godwand config protectTeammates true|false` (OP 4)
- `pvp`: 預設 `true`， 範圍 `boolean` - 法術是否會傷害或推動其他玩家。卡斯特永遠不會受傷。
- `spellTargets`: 預設 `"no_pets"`, 值 `"no_pets"` | `"all"` | `"hostile"` - 控制誰施展傷害和推動/pull. `"no_pets"` 保留已馴服的動物和被拴住的小怪（命名的小怪、村民、傀儡、盔甲架和其他小怪仍然會被擊中）； `"all"` 擊中一切； `"hostile"` 只攻擊怪物。其他玩家關注 `pvp`。

## 1. Spatial Path （1把鑰匙）

- `spatialPathCooldownTicks`: 預設 `20` （1.0 s），範圍 `0` 到 `72000` 刻度線 - 切換冷卻時間。

## 2. Singularity （2把鑰匙）

- `singularityCooldownTicks`: 預設 `[60, 120, 200]` （3秒、6秒、10秒），範圍 `int[3]` 每個 `0` 到 `72000` 刻度線 - 每個充電層的冷卻時間。
- `singularityDamageMultipliers`: 預設 `[1.0, 1.0, 1.0]`， 範圍 `float[3]` 每個 `0.0` 到 `1000.0` - 每層傷害倍數。

## 3. Earth Drill （4鍵）

- `earthDrillCooldownTicks`: 預設 `[80, 140, 220, 320]` （4秒、7秒、11秒、16秒），範圍 `int[4]` 每個 `0` 到 `72000` 刻度線 - 每個充電層的冷卻時間。
- `earthDrillDamageMultipliers`: 預設 `[1.0, 1.0, 1.0, 1.0]`， 範圍 `float[4]` 每個 `0.0` 到 `1000.0` - 每層傷害倍數。
- `earthDrillTerrainDamage`: 預設 `true`， 範圍 `boolean` - 永久的火山口和熔岩放置（需要 `terrainDamage: true`）。
- `earthDrillBlockLift`: 預設 `true`， 範圍 `boolean` - 提升真實的塊以形成旋轉鑽頭（需要 `terrainDamage: true`）。

## 4. Supernova （7鍵）

- `supernovaCooldownTicks`: 預設 `900` （45.0 s），範圍 `0` 到 `72000` 刻度線 - 冷卻時間。
- `supernovaDamageMultiplier`: 預設 `1.0`， 範圍 `0.0` 到 `1000.0` - 傷害倍數。
- `supernovaInstantKillHealthThreshold`: 預設 `50.0`， 範圍 `0.0` 到 `1,000,000.0` - 怪物數量最多 HP <= 執行（0 停用）。
- `supernovaTerrainDamage`: 預設 `true`， 範圍 `boolean` - 永久的火山口雕刻（需要 `terrainDamage: true`）。
- `supernovaBlockLift`: 預設 `true`， 範圍 `boolean` - 將接地塊剝入黑洞（需要 `terrainDamage: true`）。
- `supernovaTerrainRadius`: 預設 `120`， 範圍 `16` 到 `180` 塊 - 水平火山口半徑。
- `supernovaMaxDisplays`: 預設 `1800`， 範圍 `0` 到 `1800` - 最大軌道浮動區塊（0 禁用最大 FPS）。

## 5. Stone Cannon （3鍵）

- `stoneCannonCooldownTicks`: 預設 `[40, 80, 140, 220]` （2秒、4秒、7秒、11秒），範圍 `int[4]` 每個 `0` 到 `72000` 刻度線 - 每個充電層的冷卻時間。
- `stoneCannonDamageMultipliers`: 預設 `[1.0, 1.0, 1.0, 1.0]`， 範圍 `float[4]` 每個 `0.0` 到 `1000.0` - 每層傷害倍數。
- `stoneCannonTerrainDamage`: 預設 `true`， 範圍 `boolean` - 衝擊塊破壞（需要 `terrainDamage: true`）。

## 6. I am Atomic （5鍵）

- `atomicCooldownTicks`: 預設 `1200` （60.0 s），範圍 `0` 到 `72000` 刻度線 - 爆炸時開始的冷卻時間。
- `atomicDamage`: 預設 `9999.0`， 範圍 `0.0` 到 `1,000,000.0` - 中心損壞。
- `atomicShockwaveDamage`: 預設 `15.0`， 範圍 `0.0` 到 `1,000,000.0` - 外部地面衝擊波損壞。
- `atomicTerrainDamage`: 預設 `true`， 範圍 `boolean` - 火山口挖掘和液體清理（需要 `terrainDamage: true`）。
- `atomicTerrainRadius`: 預設 `98`， 範圍 `0` 到 `98` 塊 - 最大火山口半徑。

## 7. Fuga （8鍵）

- `fugaCooldownTicks`: 預設 `1200` （60.0 s），範圍 `0` 到 `72000` 刻度線 - 從箭頭釋放開始的冷卻時間。
- `fugaDamage`: 預設 `9999.0`， 範圍 `0.0` 到 `1,000,000.0` - 核心流星和火柱傷害。
- `fugaShockwaveDamageMultiplier`: 預設 `0.08`， 範圍 `0.0` 到 `1000.0` - 衝擊波傷害比例 `fugaDamage`。
- `fugaIgniteEntities`: 預設 `true`， 範圍 `boolean` - 爆炸和衝擊波是否會點燃實體。
- `fugaShockwaveKnockback`: 預設 `true`， 範圍 `boolean` - 衝擊波是否將敵人擊退。
- `fugaSlowness`: 預設 `true`， 範圍 `boolean` - 流星墜落的敵人是否會減速。
- `fugaTerrainDamage`: 預設 `true`， 範圍 `boolean` - 火山口挖掘（需要 `terrainDamage: true`）。
- `fugaTerrainRadius`: 預設 `48`， 範圍 `0` 到 `64` 塊 - 最大彈坑和影響半徑。

## 8. Silent Gate （9鍵）

- `gateCooldownTicks`: 預設 `1200` （60.0 s），範圍 `0` 到 `72000` 刻度線 - 彈幕結束後的冷卻時間。
- `gateBeamDamage`: 預設 `80.0`， 範圍 `0.0` 到 `1,000,000.0` - 每束光束造成傷害（最終金色光束造成 6 倍傷害）。
- `gateTargetMode`: 預設 `"hostile"`, 值 `"hostile"` | `"all"` - 門針對的是哪些生物。
- `gateTargetRadius`: 預設 `160`， 範圍 `8` 到 `256` 塊 - 施法者周圍的目標搜尋半徑。
- `gateBarrageTicks`: 預設 `400` （20.0 s），範圍 `60` 到 `600` 刻度線 - 彈幕持續時間。
- `gateWaitTicks`: 預設 `139` （~7.0 s），範圍 `40` 到 `1200` ticks - 右鍵點選指令的待機等待時間。
- `gateSkyCircles`: 預設 `220`， 範圍 `8` 到 `256` - 天空魔法陣的數量。
- `gateTerrainDamage`: 預設 `true`， 範圍 `boolean` - 光束撞擊時出現小隕石坑（需要 `terrainDamage: true`）。
- `gateCraterRadius`: 預設 `3`， 範圍 `0` 到 `6` 塊 - 每束的彈坑半徑。

## 9. Purple （27鍵）

- `blueCooldownTicks`: 預設 `60` （3.0 s），範圍 `0` 到 `72000` 刻度線 - 藍色消失時開始藍色冷卻時間。
- `redCooldownTicks`: 預設 `80` （4.0 s），範圍 `0` 到 `72000` 刻度線-紅色冷卻時間從紅色發射時開始。
- `purpleCooldownTicks`: 預設 `1200` （60.0 s），範圍 `0` 到 `72000` 刻度線 - 完整 Purple 全程鎖定藍色和紅色；小的 Purple 和 Purple 球形鎖均為 1/4 該值的值（預設 300 個刻度/15 秒）。
- `blueReadyDamage`: 預設 `50.0`， 範圍 `1.0` 到 `1,000,000.0` - 藍色必須造成真實傷害（不包括過度殺戮）才能做好準備。
- `blueReadyKills`: 預設 `3`， 範圍 `1` 到 `1000` - 怪物殺死了藍色，需要做好準備。
- `blueCoreDamage`: 預設 `20.0`， 範圍 `0.0` 到 `1,000,000.0` - 每 5 個刻度造成傷害 (0.25
- `bluePullRadius`: 預設 `8`， 範圍 `2` 到 `16` 塊 - 拉動生物的半徑。
- `blueEatRadius`: 預設 `5`， 範圍 `0` 到 `8` 塊 - 地形塊吃半徑。
- `blueChargeTicks`: 預設 `160` （8.0 s），範圍 `20` 到 `600` 刻度線 - 藍色的最大保持時間。
- `blueAnchorTicks`: 預設 `160` （8.0 s），範圍 `20` 到 `1200` 滴答聲 - 錨定就緒的藍色漂浮到位的時間。
- `redChargeTicks`: 預設 `50` （2.5 s），範圍 `10` 到 `200` 刻度線 - 紅色達到充滿電的保持時間。
- `redDamage`: 預設 `500.0`， 範圍 `0.0` 到 `1,000,000.0` - 完全充電紅色傷害（部分充電比例為 20%-100%）。
- `redRange`: 預設 `100`， 範圍 `8` 到 `160` 方塊 - 紅色的最大飛行範圍。
- `redTunnelRadius`: 預設 `2`， 範圍 `0` 到 `4` 塊 - 紅色飛行隧道的半徑。
- `redCraterRadius`: 預設 `5`， 範圍 `0` 到 `8` 方塊 - 紅色影響半徑/end 火山口。
- `purpleRadius`: 預設 `48`， 範圍 `0` 到 `64` 塊 - 完整 Purple 彈坑球半徑（損壞達到 1.5x = 72 塊）。
- `purpleDamage`: 預設 `9999.0`， 範圍 `0.0` 到 `1,000,000.0` - 滿的 Purple 爆炸傷害（以及小型的基礎 Purple / Purple 領域）。
- `blueTerrainDamage`: 預設 `true`， 範圍 `boolean` - 讓藍色吃地形塊（需要 `terrainDamage: true`）。
- `redTerrainDamage`: 預設 `true`， 範圍 `boolean` `terrainDamage: true`）。
- `purpleTerrainDamage`: 預設 `true`， 範圍 `boolean` - 讓我們 Purple， 小的 Purple 和 Purple 球體擦除地形，抬起地面塊並弄髒火山口（需要 `terrainDamage: true`）。
- `smallPurple`: 預設 `true`， 範圍 `boolean` - 啟用小型 Purple 當紅色擊中未準備好的藍色或部分紅色擊中藍色時；關閉表示紅色經過。
- `smallPurpleStrength`: 預設 `1.0`， 範圍 `>= 0.0` (float) - 鱗片小 Purple 火山口/damage 和 Purple 球體損壞。
- `purpleAssist`: 預設 `2.0`， 範圍 `>= 0.0`
- `purpleNeedsFullRed`: 預設 `true`， 範圍 `boolean` - 滿的 Purple 需要充滿電的紅色（如果為 false，則允許任何紅色變為就緒的藍色）。
- `horizonCooldownTicks`（1.10.0 新增）: 預設 `1800`（90.0 秒），範圍 `0` 到 `72000` tick - Event Horizon 冷卻。
- `horizonDomainTicks`（1.10.0 新增）: 預設 `400`（20.0 秒），範圍 `100` 到 `7200` tick - Event Horizon 展開後定住敵人的時間。
- `horizonDamage`（1.10.0 新增）: 預設 `0.0`，範圍 `0.0` 到 `5000.0` - 對 Event Horizon 內被定住敵人的每秒傷害（`0` = 無）。

## 10. Block Dominion （11 個按鍵）

- `blockDominionCooldownTicks`: 預設 `80` （4.0 s），範圍 `0` 到 `72000` 刻度線 - 轉彎後的冷卻時間 Block Dominion 起飛、俯衝降落或機翼飛行到期。
- `blockDominionCapacity`: 預設 `48`， 範圍 `4` 到 `96` 塊 - 您可以一次控制的最大軌道塊數。
- `blockDominionDamage`: 預設 `45.0`， 範圍 `0.0` 到 `1,000,000.0` Monolith Cage。
- `blockDominionBlastRadius`: 預設 `2.5`， 範圍 `0.0` 到 `16.0`
- `blockDominionCraterRadius`: 預設 `1.8`， 範圍 `0.0` 到 `8.0` 塊 - 發射塊擊中時的彈坑半徑（需要 `terrainDamage` 和 `blockDominionTerrainDamage` 已啟用）。
- `blockDominionProjectileSpeed`: 預設 `3.2`， 範圍 `0.5` 到 `10.0`
- `blockDominionTerrainDamage`: 預設 `true`， 範圍 `boolean` - 什麼時候 `false`，進入安全模式：召喚臨時方塊而不佔用或破壞任何世界方塊，不留下彈坑，並且在關閉時乾淨地消失。
- `blockDominionWingMaxTicks` [新在 1.8.0]: 預設 `0` （無限制），範圍 `0` 到 `72000` 刻度 - 最大連續 Block Wings
- `blockDominionWingMaxSpeedBps` [新在 1.10.0]: 預設 `62.0`，範圍 `20.0` 到 `100.0` 格/秒 - 調整 Block Wings 的最高飛行速度（也可透過 `/godwand config wingMaxSpeed` 設定）。
- `blockDominionLandingCooldown` [新在 1.8.0]: 預設 `true`， 範圍 `boolean` - 開始 Block Dominion 猛擊時立即冷卻 Block Wings （流星俯衝或英雄登陸）。
- `blockDominionAllowUnbreakable` [新在 1.8.1]: 預設 `false`， 範圍 `boolean` - 允許 Block Dominion 舉起並投擲基岩、障礙物和其他牢不可破的完整方塊（預設關閉以確保正常生存世界的安全）。

## 11. Sword Rain （10 個按鍵 - 新功能 1.8.0）

- `swordCooldownTicks` [新在 1.8.0]: 預設 `1200` （60.0 s），範圍 `0` 到 `72000` 刻度線 - 之後的冷卻時間 Sword Rain 完成。
- `swordDamage` [新在 1.8.0]: 預設 `40.0`， 範圍 `0.0` 到 `1,000,000.0` - 風暴彈幕期間每把靈劍造成的傷害。
- `swordFinisherDamage` [新在 1.8.0]: 預設 `9999.0`， 範圍 `0.0` 到 `1,000,000.0` - 巨大的開天（Heaven-Cleaving Blade）終結者的傷害。
- `swordFinisherRadius` [新在 1.8.0]: 預設 `24`， 範圍 `0` 到 `48`
- `swordTargetMode` [新在 1.8.0]: 預設 `"hostile"`, 值 `"hostile"` | `"all"` - 劍風暴針對的是哪些生物（仍尊重 `spellTargets` 和 `pvp` 擊中時）。
- `swordTargetRadius` [新在 1.8.0]: 預設 `224`， 範圍 `8` 到 `256` 塊 - 施法者周圍的目標搜尋半徑。
- `swordWaitTicks` [新在 1.8.0]: 預設 `139` （~7.0 s），範圍 `40` 到 `1200` ticks - 自動啟動之前右鍵點選指令的待機等待時間。
- `swordSkySwords` [新在 1.8.0]: 預設 `1200`， 範圍 `500` 到 `1300` - 天上召喚的金色靈劍總數（越低越流暢 FPS）。
- `swordTerrainDamage` [新在 1.8.0]: 預設 `true`， 範圍 `boolean` - 允許 Sword Rain 隕石坑和熾熱的地裂縫（需要 `terrainDamage: true`）。
- `swordFissureLength` [新在 1.8.0]: 預設 `160`， 範圍 `8` 到 `160` 塊 - 由修整者雕刻的熾熱地裂縫的長度。

## 12. Ice Domain （18 鍵 - 新功能 1.9.0）

- `iceCooldownTicks` [新在 1.9.0]: 預設 `2400` （120.0 s），範圍 `0` 到 `72000` 刻度線 - 之後的冷卻時間 Ice Domain 結束。
- `iceDomainRadiusBlocks` [新在 1.9.0]: 預設 `160`， 範圍 `32` 到 `256` 塊 - 晶體的半徑 Ice Domain 和時間穹頂。
- `iceDomainTicks` [新在 1.9.0]: 預設 `1200` （60.0 s），範圍 `100` 到 `7200` 刻度線 - 最大活動持續時間 Ice Domain。
- `iceFreezeTicks` [新在 1.9.0]: 預設 `300` （15.0 s），範圍 `40` 到 `2400` 刻度線 - 持續時間目標在被擊中時保持凍結狀態 Ice Domain 移動。
- `iceNearFreezeBlocks` [新在 1.9.0]: 預設 `4`， 範圍 `0` 到 `16` 方塊 - 域內施法者周圍的近距離霜凍半徑（`0` 禁用）。
- `iceTimeScale` [新在 1.9.0]: 預設 `0.0`， 範圍 `0.0` 到 `1.0` - 時空穹頂內的時間速度（`0.0` = 全時間停止， `1.0` = 正常速度；可調式住在 K）。
- `iceThawTicks` [新在 1.9.0]: 預設 `60` （3.0 s），範圍 `10` 到 `600` 刻度線 - 域結束時的平滑解凍持續時間。
- `iceWeakTicks` [新在 1.9.0]: 預設 `200` （10.0 s），範圍 `0` 到 `2400` 刻度線 - 目標解凍後應用的虛弱持續時間（`0` 禁用）。
- `iceTerrainDamage` [新在 1.9.0]: 預設 `true`， 範圍 `boolean` - 允許 Frost Lance 隕石坑， Slash 切割和永久水晶簇（需要 `terrainDamage: true`）。
- `icePermanentClusters` [新在 1.9.0]: 預設 `5`， 範圍 `0` 到 `12` - 領域結束後留下的永久水晶簇的數量（當地形傷害開啟時）。
- `iceMovesWithoutDomain` [新在 1.9.0]: 預設 `true`， 範圍 `boolean` - 允許 Frost Lance, Slash， 和 Frost Aura 被施放到活動之外 Ice Domain。
- `iceDiveCooldownTicks` [新在 1.9.0]: 預設 `80` （4.0 s），範圍 `0` 到 `1200` 刻度線 - 冷卻時間 Frost Lance （左鍵單擊）。
- `iceDiveDamage` [新在 1.9.0]: 預設 `24.0`， 範圍 `0.0` 到 `1,000,000.0` - AoE 的衝擊損傷 Frost Lance。
- `iceAuraRadius` [新在 1.9.0]: 預設 `16`， 範圍 `4` 到 `48` 塊 - 到達半徑 Frost Aura 波浪（按住右鍵單擊）。
- `iceAuraDamage` [新在 1.9.0]: 預設 `2.0`， 範圍 `0.0` 到 `1,000,000.0` - 每傷害 Frost Aura 脈衝（5個脈衝/sec）。
- `iceAuraCooldownTicks` [新在 1.9.0]: 預設 `120` （6.0 s），範圍 `0` 到 `1200` 滴答聲 - 釋放後的冷卻時間 Frost Aura。
- `iceSlashCooldownTicks` [新在 1.9.0]: 預設 `400` （20.0 s），範圍 `0` 到 `2400` 刻度線 - 冷卻時間 Slash （潛行+左鍵點選）。
- `iceSlashDamage` [新在 1.9.0]: 預設 `40.0`， 範圍 `0.0` 到 `1,000,000.0` - 造成的傷害 Slash （粉碎已經凍結的目標）。

## 13. Crimson Shrine（17 項設定 - 1.10.0 新增）

- `rendDamage`（**Rend / hit**）：預設 `12.0`，範圍 `0.0` 到 `5000.0` - 在領域外施放 Rend 連斬時，前幾斬的傷害。
- `rendDomainDamage`（**Rend in Shrine**）：預設 `16.0`，範圍 `0.0` 到 `5000.0` - 展開神社時，取代 `rendDamage` 的前幾斬較高傷害。
- `rendFinalDamage`（**Rend finisher**）：預設 `24.0`，範圍 `0.0` 到 `5000.0` - Rend 連斬最後一下終結斬的傷害（領域內外皆適用）。
- `rendCooldownTicks`：預設 `80`（4.0 秒），範圍 `0` 到 `1200` tick - Rend 連斬冷卻。
- `cleaveDamage`（**Cleave**）：預設 `22.0`，範圍 `0.0` 到 `5000.0` - Cleave 第一下主斬擊的傷害。
- `pursuitDamage`（**Cleave / follow-up**）：預設 `7.0`，範圍 `0.0` 到 `5000.0` - 目標中了 Cleave 後若仍存活，每次自動浮空追擊連斬的傷害。
- `chainDamage`（**Cleave / chain**）：預設 `9.0`，範圍 `0.0` 到 `5000.0` - 連鎖斬擊周圍 10 格內最多 6 名敵人的傷害（**僅在展開神社時觸發**）。
- `cleaveCooldownTicks`：預設 `120`（6.0 秒），範圍 `0` 到 `1200` tick - Cleave 冷卻。
- `worldSlashDamage`（**World Slash**）：預設 `1500.0`，範圍 `0.0` 到 `50000.0` - 蓄滿 World Slash 的單次傷害（最遠可達 192 格）。
- `worldCooldownTicks`：預設 `-1`（75.0 秒），範圍 `-1` 到 `72000` tick - World Slash 冷卻（`-1` 使用內建 75 秒預設值）。
- `shrineDamage`（**Shrine / hit**）：預設 `6.0`，範圍 `0.0` 到 `5000.0` - 神社展開期間，每輪自動斬擊對領域內敵人造成的傷害。
- `shrineDomainTicks`：預設 `600`（30.0 秒），範圍 `100` 到 `7200` tick - 神社持續時間。
- `shrineCooldownTicks`：預設 `-1`（180.0 秒），範圍 `-1` 到 `72000` tick - 神社冷卻（`-1` 使用內建 180 秒預設值）。
- `rendTerrain`：預設 `true`，範圍 `boolean` - Rend 可切開方塊。
- `cleaveTerrain`：預設 `true`，範圍 `boolean` - Cleave 可切開方塊。
- `worldSlashTerrain`：預設 `true`，範圍 `boolean` - World Slash 可切開方塊。
- `worldSlashUnbreakable`：預設 `false`，範圍 `boolean` - World Slash 連基岩等無法破壞的方塊也能切開。
- `shrineTerrain`：預設 `true`，範圍 `boolean` - 神社斬擊可切開方塊。

## Enuma Elish

- `enumaCooldownTicks` (`1800`) — 冷卻刻數（90 秒）
- `enumaLength` (`240`) — 射程（格）
- `enumaWidth` (`112`) — 最大寬度（格）
- `enumaDamage` (`84`) — 每次命中的傷害
- `enumaFinalDamage` (`360`) — 最後爆炸傷害
- `enumaTerrain` (`true`) — 啟用 `terrainDamage` 時允許破壞地形
- `enumaTerrainBudget` (`8192`) — 每刻方塊預算。設為 0 可停用破壞

## Radiant Ki

- `kiTeleportRange` (`192`，`8` 至 `256`) — Flash Step 距離（格）
- `kiBeamDamage` (`60`，`0` 至 `50000`) — Ki Wave 每次命中的傷害
- `kiBeamTerrain` (`true`) — 啟用 `terrainDamage` 時，Ki Wave 會破壞地形
- `kiTeleportCooldownTicks` (`0`，`0` 至 `72000`) — Flash Step 冷卻
- `kiBeamCooldownTicks` (`0`，`0` 至 `72000`) — Ki Wave 冷卻，從氣功波結束時計算
- `instinctTicks` (`1200`) — Silver Sense 持續時間（60 秒）。`0` 表示持續到再次按下左鍵 + 右鍵。其他數值限制在 `100` 至 `72000`
- `instinctCooldownTicks` (`1200`，`0` 至 `72000`) — Silver Sense 冷卻（60 秒）
- `instinctDodgePlayers` (`true`) — Silver Sense 也會閃避其他玩家。設為 `false` 時，他們的攻擊與技能能影響你
- `instinctDodgeKill` (`true`) — Silver Sense 從覺醒開始就會閃避 `/kill`
- `kiBombDamage` (`1200`，`0` 至 `50000`) — World Sphere 傷害
- `kiBombRadius` (`20`，`4` 至 `48`) — World Sphere 傷害半徑（格）。坑洞更寬，預設約 58 格
- `kiBombTerrain` (`true`) — 啟用 `terrainDamage` 時，World Sphere 會破壞地形
- `kiBombCooldownTicks` (`1800`，`0` 至 `72000`) — World Sphere 冷卻（90 秒）
