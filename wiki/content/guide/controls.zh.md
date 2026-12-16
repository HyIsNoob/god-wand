---
title: '控制和命令'
---

## 控制

- **抓住 V:** 開啟多頁技能輪盤（每頁 10 個技能 - 第 2 頁包含 **Sword Rain**、**Ice Domain** 和 **Crimson Shrine**;滾動、點擊 `< / >`，或按 `A`/`D`/`←`/`→`/`Tab` 來切換頁面）。您也可以在選項 -> 控制 -> 按鍵綁定 -> 中綁定**下一個技能**和**上一個技能** God Wand （用於鍵盤或遊戲手把）。
- **右鍵：** 使用選定的技能（點擊/hold 充電；命令 Silent Gate 或者 Sword Rain 等待時；按住紅色鍵 Purple 模式;火力阻擋或保持快速齊射 Block Dominion;保留**Frost Aura** 在 Ice Domain; *_潛行 + 右鍵_ 施法或結束 Ice Domain）。
- **左鍵點選：**
  - 在 **Purple**：按住藍色；按住右鍵點擊 Purple 領域。
  - 在 **Block Dominion**： `Shift + Left-Click` 打開它/off; 左鍵點選舉起一個方塊，從地面拉起最多 24 個方塊/walls/pillars （瞄準空氣），或將生物困在 Monolith Cage （8 個區塊）。
  - 在 **Ice Domain**：左鍵啟動**Frost Lance**; `Sneak + Left-Click` 觸發器**Slash**（或按住滑鼠左鍵單擊 Frost Aura）。
  - 在 **Crimson Shrine**：左鍵施放 **Cleave**（按住可衝刺）；按住右鍵施放 **Rend** 連斬；同時按住兩鍵、蓄滿後放開施放 **World Slash**；`潛行 + 右鍵` 展開或關閉神社。
  - 在 **Purple**：`潛行 + 右鍵` 展開或關閉 **Event Horizon**。
  - 在所有其他模式下：普通近戰攻擊造成 5 點傷害。
- **按兩下 Space （Block Dominion, 6+ 塊):** 展開或折疊 Block Wings （`Shift + Space` 開關懸停/Glide, `Ctrl` 或者 `Space` 提升， `Shift + Right-Click` 雨勢減弱，飛行流星俯衝時請直視下方）。
- **按兩下 Shift （Block Dominion, 4+ 塊):** 提高、停止或召回暫時 **Sky Pillar**（4–48 塊）。按 `Space` 跳出，或 `Double-tap Space` Block Wings。
- **K:** 開啟 4 個標籤設定選單（魔杖外觀，**VFX 品質全/Lite**、過場動畫、冰上移動攝影機、技能聲音音量、技能 HUD，控制指南，徒手，紅色後座力， Purple：第三人稱，視覺效果，加上現場 OP 4 級伺服器調優）。
- **Shift:** 形成臨時橋樑 Spatial Path;取消 Silent Gate 成型時， Sword Rain 等待或充電時紅色；結合右鍵投射/end Ice Domain 或左鍵單擊 Slash。
- **Esc 或者 F5 `Esc` 也取消 Sword Rain 等待時）。

## 管理命令

- `/godwand lock <skill>` （OP 2級）：將持有的魔杖鎖定為一項技能（`spatial_path`, `singularity`, `earth_drill`, `supernova`, `stone_cannon`, `atomic`, `fuga`, `silent_gate`, `purple`, `block_dominion`, `sword_rain`, `ice_domain`, `crimson_shrine`）。
- `/godwand unlock` （OP 2級）：解鎖持有的魔杖。
- `/godwand reset_cooldowns [players]` （OP
- `/godwand config status` / `/godwand config reload` （OP 等級 4)：顯示目前即時伺服器設定或重新載入 `config/godwand-server.json` 無需重新啟動。
- `/godwand config <terrainDamage|pvp|allowUnbreakable|landingCooldown> <true|false>` (OP 等級 4)：即時切換主要伺服器選項並儲存至 `godwand-server.json`。
- `/godwand config spellTargets <no_pets|all|hostile>` | `damageMultiplier <0..100>` | `cooldownMultiplier <0..100>` | `wingMaxSeconds <0..3600>` | `skill <enable|disable> <skill>` (OP 等級 4)：即時調整目標、倍率、Block Wings 計時器或啟用/停用技能。
