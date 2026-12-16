---
title: 'Crimson Shrine'
---

1.10.0 新增。位於**技能輪第 2 頁**。一套近戰斬擊技能，附帶開放式領域：

- **Rend（按住右鍵）：** 快速連斬，最後以更強的終結斬收尾。每擊 `rendDamage`（12），終結斬 `rendFinalDamage`（24），在神社內為 `rendDomainDamage`（16）。冷卻：`rendCooldownTicks`（4 秒 / 80 tick）。
- **Cleave（左鍵，按住可衝刺）：** 一記重斬，附帶追擊與連鎖傷害。`cleaveDamage`（22）、`pursuitDamage`（7）、`chainDamage`（9）。冷卻：`cleaveCooldownTicks`（6 秒 / 120 tick）。
- **World Slash（同時按住左鍵 + 右鍵）：** 蓄滿後放開，揮出一道巨大的斬擊。`worldSlashDamage`（1,500）。冷卻：`worldCooldownTicks`（`-1` 使用預設 75 秒 / 1500 tick）。
- **Crimson Shrine（潛行 + 右鍵）：** 展開神社，擁有專屬過場動畫與音樂。這是以你為中心、最遠 100 格的開放式領域，在 `shrineDomainTicks`（30 秒 / 600 tick）內以斬擊覆蓋整個區域，每擊造成 `shrineDamage`（6）。再按一次可提前關閉。冷卻：`shrineCooldownTicks`（`-1` 使用預設 180 秒 / 3600 tick）。
- **地形：** `rendTerrain`、`cleaveTerrain`、`worldSlashTerrain` 和 `shrineTerrain`（預設皆為 `true`）允許各招式切開方塊。關閉 `terrainDamage` 會停用全部。
- **音樂：** 在 `K` 中調整 **Domain BGM**。設為 0% 時會靜音音樂，但保留音效。
