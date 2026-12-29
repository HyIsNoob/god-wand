---
title: 'Crimson Shrine'
---

1.10.0 新增，位於**技能輪盤第 2 頁**。近戰斬擊套組，搭配專屬開放式領域：

- **Rend（按住右鍵）：** 快速連斬並以強力的終結斬收尾；展開神社時前幾斬傷害更高。冷卻：`rendCooldownTicks`（4 秒）。
- **Cleave（左鍵，按住可衝刺）：** 鎖定目標的重斬。若目標未死亡，會觸發自動追擊斬持續浮空連切；展開神社時還會連鎖波及周圍 10 格內最多 6 名敵人。冷卻：`cleaveCooldownTicks`（6 秒）。
- **World Slash（同時按住左鍵 + 右鍵）：** 蓄滿後放開，向前斬出長達 192 格的巨型斬擊。冷卻：`worldCooldownTicks`（預設 75 秒）。
- **Crimson Shrine（潛行 + 右鍵）：** 展開寬達 100 格的開放式領域並播放專屬過場動畫與音樂，在 `shrineDomainTicks`（30 秒）內持續斬擊領域內所有敵人。再按一次**潛行 + 右鍵**可提前關閉。冷卻：`shrineCooldownTicks`（預設 180 秒）。
- **地形：** `rendTerrain`、`cleaveTerrain`、`worldSlashTerrain` 與 `shrineTerrain`（預設皆為開啟）控制各招式是否切開方塊；關閉 **Terrain Damage** 會一次停用全部。`worldSlashUnbreakable`（預設關閉）讓 World Slash 能切開基岩；開啟後若切穿世界底部，可能會掉入虛空。
- **音樂與鏡頭：** 在 **K** 調整 **Domain BGM**（`0%` 靜音音樂並保留音效）；可在 **K** → Client 開關 **Crimson Shrine camera**、**Cleave camera** 與 **World Slash camera**。

## `K` 選單中的傷害設定說明

| `K` 選單名稱 | 設定鍵名 | 預設值 | 實際影響範圍 |
| --- | --- | --- | --- |
| **Rend / hit** | `rendDamage` | `12` | 在領域外施放 Rend 連斬時，前面幾下斬擊的傷害。 |
| **Rend in Shrine** | `rendDomainDamage` | `16` | 展開 Crimson Shrine 時，取代 **Rend / hit** 的較高傷害。 |
| **Rend finisher** | `rendFinalDamage` | `24` | Rend 連斬最後一下終結斬的傷害（領域內外皆適用）。 |
| **Cleave** | `cleaveDamage` | `22` | Cleave 第一下主斬擊的傷害。 |
| **Cleave / follow-up** | `pursuitDamage` | `7` | 目標中了 Cleave 後若仍存活，每次自動追擊連斬的傷害。 |
| **Cleave / chain** | `chainDamage` | `9` | 連鎖斬擊周圍 10 格內最多 6 名敵人的傷害（**僅在展開神社時觸發**）。 |
| **World Slash** | `worldSlashDamage` | `1500` | 蓄滿施放 World Slash 的單次傷害。 |
| **Shrine / hit** | `shrineDamage` | `6` | 神社展開期間，每輪自動斬擊對領域內敵人造成的傷害。 |
