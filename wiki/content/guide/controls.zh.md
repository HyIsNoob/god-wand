---
title: '控制與指令'
---

## 控制

- 選擇 [Enuma Elish](/skills/enuma-elish)，按右鍵召喚 Ea。蓄力完成後瞄準，再按一次右鍵發射。
- [Radiant Ki](/skills/radiant-ki)：按住左鍵瞄準 Flash Step，按住右鍵蓄力 Ki Wave，按左鍵 + 右鍵啟動 Silver Sense，或按潛行鍵 + 右鍵施放 World Sphere（右鍵投擲）。

- **按住 V：** 開啟兩頁技能輪盤（第 2 頁包含 **Sword Rain**、**Ice Domain**、**Crimson Shrine**、**Enuma Elish** 與 **Radiant Ki**；滾輪、點擊 `< / >`，或按 `A`/`D`/`←`/`→`/`Tab` 切換頁面）。也可在 Minecraft 按鍵設定中綁定**下一個 / 上一個技能**。
- **主技能鍵 / 副技能鍵（可選）：** 在 Minecraft 按鍵設定中綁定後，手持法杖時可用按鍵代替滑鼠。主技能鍵等同左鍵，副技能鍵等同右鍵，同時按住兩鍵即可施放需要雙鍵的技能。
- **右鍵：** 施放或蓄力目前技能（等待時啟動 Silent Gate 或 Sword Rain；Purple 中按住施放 **Red**；Block Dominion 中單發或按住連射方塊；Ice Domain 中按住施放 **Frost Aura**；Crimson Shrine 中按住施放 **Rend** 連斬）。
- **左鍵：**
  - **Crimson Shrine：** **Cleave**（按住可衝刺）；同時按住**左鍵 + 右鍵**並於蓄滿後放開施放 **World Slash**。
  - **Ice Domain：** **Frost Lance**；**潛行 + 左鍵**施放 **Slash**（或在按住 Frost Aura 時點左鍵）。
  - **Purple：** 按住召喚 **Blue**；同時按住**左鍵 + 右鍵**施放 **Hollow Purple**。
  - **Block Dominion：** **Shift + 左鍵**開關；點方塊舉起、對空氣一次拉起最多 24 個方塊，或點生物關進 **Monolith Cage**（消耗 8 個方塊）。
  - **其他技能：** 一般近戰攻擊（5 點傷害）。
- **潛行 + 右鍵：** 展開或關閉 **Crimson Shrine**、**Event Horizon**（Purple 模式）或 **Ice Domain**；使用 Block Wings 飛行時向下灑落方塊。
- **連按兩次 Space（Block Dominion，6 個方塊以上）：** 展開或收起 **Block Wings**（`Shift + Space` 切換懸停／滑翔，按住 `Ctrl` 或 `Space` 加速，飛行時直視下方進入 **Meteor Dive**）。
- **連按兩次 Shift（Block Dominion，4 個方塊以上）：** 升起、暫停或收回 **Sky Pillar**（按 `Space` 躍起，或**連按兩次 Space**直接轉為 Block Wings）。
- **K：** 開啟 4 分頁設定選單（魔杖外觀、**VFX 品質 Full / Lite**、過場動畫、**Domain BGM** 與技能音效、HUD、操作指南，以及管理員即時伺服器設定）。
- **Shift：** 在 Spatial Path 生成臨時橋樑；取消成型中的 Silent Gate、等待中的 Sword Rain、召喚中的 Enuma Elish（準備完成後改為下降） 或蓄力中的 Red。
- **Esc 或 F5：** 跳過目前過場鏡頭（`Esc` 也能取消等待中的 Sword Rain）。

## 管理員指令

- `/godwand lock <skill>`（OP 2）：將手持魔杖鎖定為單一技能（`spatial_path`、`singularity`、`earth_drill`、`supernova`、`stone_cannon`、`atomic`、`fuga`、`silent_gate`、`purple`、`block_dominion`、`sword_rain`、`ice_domain`、`crimson_shrine`、`enuma_elish`、`ki`）。
- `/godwand unlock`（OP 2）：解鎖手持魔杖。
- `/godwand reset_cooldowns [players]`（OP 4）：立即清除所有技能冷卻。
- `/godwand config status` / `/godwand config reload`（OP 4）：查看目前伺服器設定，或免重啟重新載入 `config/godwand-server.json`。
- `/godwand config <terrainDamage|pvp|allowUnbreakable|landingCooldown> <true|false>`（OP 4）：即時切換主要伺服器開關。
- `/godwand config spellTargets <no_pets|all|hostile>` | `damageMultiplier <0..100>` | `cooldownMultiplier <0..100>` | `wingMaxSeconds <0..3600>` | `wingMaxSpeed <20..100>` | `skill <enable|disable> <skill>`（OP 4）：即時調整目標、倍率、Block Wings 飛行上限與最高速度，或啟用／停用個別技能。
