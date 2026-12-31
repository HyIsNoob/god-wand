---
title: '發行說明'
---

## 1.12.2

- 使用 Silver Sense 起飛時不再自動向前衝。想加速時按 Ctrl。
- Minecraft 1.20.1：安裝 Sodium 且玩家頭上顯示名牌時（例如使用 Essential），Flash Step 不再導致遊戲崩潰。
- Minecraft 1.21.11 Fabric：穿著盔甲使用 Flash Step 不再導致遊戲崩潰。
- Fabric 搭配 Iris：Flash Step 的落點人影與身體光痕會顯示在正確位置。
- 修正 Ice Domain 招式擊殺另一名 Ice Domain 使用者時伺服器崩潰的問題。
- Ice Domain 或 Monolith Cage 結束後，生物不再一直凍結或飄浮。
- 飛行途中離開遊戲，重新加入後不再失去重力。
- 使用舊版 Block Wings 飛行檢查的附加模組需要更新。

## 1.12.1

- I am Atomic 與 Fuga 改為按兩次右鍵，不必再按住：第一次開始，第二次發射。
- World Sphere：凝聚時按潛行鍵可取消。
- 蓄力或發射 Ki Wave 時可以緩慢行走，並有行走動畫。
- 新增伺服器選項 `worldSlashUnbreakable`，讓 World Slash 能切開基岩（預設關閉）。
- 穿過地獄或終界傳送門後，Silver Sense 會繼續生效。
- 在流動的熔岩中，Silver Sense 不再把你一路推到頂部。
- 在水中飛行時不再變成游泳姿勢。
- 站在靈魂沙和泥巴上時，可以直接走上旁邊的方塊。
- 請同時更新伺服器與客戶端。

## 1.12.0

- 新技能：**Radiant Ki**，位於技能輪第二頁。
- **Flash Step：**按住左鍵瞄準，放開瞬移。
- **Ki Wave：**按住右鍵蓄力，放開發射能破壞地形的光束。
- **Silver Sense：**按左鍵 + 右鍵，閃避幾乎所有傷害，可以飛行並直接走上方塊。按住 W + Ctrl 並朝下飛，可俯衝撞擊地面。
- **World Sphere：**按潛行鍵 + 右鍵凝聚巨大光球，再按右鍵投擲。
- 與部分世界生成模組一起使用時，建立世界不再當機（感謝 Somnath553）。
- Ice Domain 必須完全關閉後才能再次施放，即使冷卻時間設為 0。
- 請同時更新伺服器與客戶端。

## 1.11.2

- Enuma Elish 準備完成後可以自由飛行，隨時發射。空白鍵上升，潛行鍵下降。
- 準備完成後若要取消 Enuma Elish，請切換到其他快捷欄位。召喚過程中仍可按潛行鍵取消。
- 首領無法再把你拉出 Enuma Elish 的過場。
- 發射或取消 Enuma Elish 後不會受到摔落傷害。
- 請同時更新伺服器與客戶端。

## 1.11.1

- 修正遊戲或伺服器運行緩慢時，Enuma Elish 的過場動畫、劍與鏡頭來回抖動的問題。
- 發射後的下降過程更加流暢，多人遊戲中同樣適用。

## 1.11.0

- 選擇 **Enuma Elish**，按右鍵召喚 Ea。蓄力完成後瞄準，再按一次右鍵發射。
- 可將魔杖外觀切換為 Ea，或用鐵砧為獄髓劍重新命名，展示七款武器外觀。
- 預設開啟**保護隊友**，支援 Minecraft 隊伍與 FTB Teams。
- 附加模組現在可讓同伴施放 Enuma Elish。Touhou Little Maid 需搭配更新後的相容附加模組。
- 修正 Fabric 上其他模組（例如 TACZ）的瞄準縮放失效問題。
- 開啟空手施法時，Crimson Shrine 在第三人稱視角不再顯示魔杖。

## 1.10.6

- 修復 Cataclysm 的頭目在 Event Horizon 結束後消失的問題。
- 修復進入世界時誤顯示 Block Dominion 尚未解鎖的訊息。

## 1.10.5

- 修復雲層穿透 Supernova 和 Crimson Shrine 開場動畫的問題。
- 修復 Forge 1.20.1 與 Legends Mod 一起使用時的啟動崩潰問題。
- 改善 1.21.11 上 Cleave、Rend 和領域的畫面效果。修復 Rend 結束時角色頭部擋住視線的問題。
- 新增德文翻譯，並更新魔杖說明，列出全部 13 種法術。

## 1.10.4

- 修復在安裝 Create 或其他啟用 stencil 模組的整合包中，Cleave／Rend 畫面變灰、Event Horizon 卡在舊畫面，以及兩個領域內的生物或周圍方塊消失的問題。
- 修復在 1.21.11、26.1.2 與 26.3 開啟光影時，於 Event Horizon 內施放 Blue、Red 或 Hollow Purple 出現遮擋錯誤或球體消失的問題。
- 修復 Hollow Purple 射程過遠或飛入未載入區塊時永遠停在半空中的問題。

## 1.10.3

- Event Horizon 的範圍大幅擴大：周圍 48 格、上方 40 格、下方 16 格。凋零怪與其他模組的 Boss 也會被拉入。
- 開場過場動畫不再被附近的生物擋住施法者。
- 修復使用 Embeddium/Sodium 且畫質為「流暢」時，兩個領域內出現灰色雲帶的問題。
- 新增可選的**主技能鍵 / 副技能鍵**（按鍵設定）：手持法杖時可代替左鍵/右鍵，同時按住兩鍵可施放雙鍵技能。

## 1.10.2

- 修復雲層穿透 Event Horizon 與 Crimson Shrine 的問題。
- Event Horizon 到期時會順暢碎裂，轉場不再短暫露出基岩地面。

## 1.10.1

- 恢復啟用光影包時消失的技能特效，並修復顏色錯誤、畫面卡在閃光及終界黑屏。
- 修復生物在兩個領域中消失的問題。附有忠誠的三叉戟會正常返回，敵人在 Event Horizon 結束後會再定身 5 秒。
- Crimson Shrine 現在能摧毀終界水晶，並在地形上留下更自然的斬痕。箱子、機器和龍蛋仍受保護。
- 修復 Event Horizon 造成的世界警告，並改善 Block Wings 與動畫及鏡頭附加模組的相容性。

## 1.10.0

- **新技能 #13 — Crimson Shrine（第 2 頁）：** 按住**右鍵**施放 Rend 連斬，**左鍵**施放 Cleave，或同時按住兩鍵、蓄滿後放開施放 World Slash。**潛行 + 右鍵**展開神社，一個充滿斬擊的巨大開放領域。
- **新領域 — Event Horizon（Purple）：** **潛行 + 右鍵**把附近的敵人拉進封閉虛空，讓它們無法移動或反擊，再用 Blue、Red 或 Hollow Purple 收尾。
- **領域音樂：** 兩個領域都有專屬過場動畫與音樂。在 **K** 選單調整 **Domain BGM**（0% 會靜音音樂並保留音效）。
- **飛行速度與神社模型：** 在 **K** 新增 **Wing Max Speed**（`20–100 blocks/s`）調整 Block Wings 最高飛行速度，並更新 Crimson Shrine 模型，使各角度都更貼合地面。
- **修復與最佳化：** 26.3 上 Purple 與 Ice Domain 的 **Lite** 模式更流暢；Forge 1.20.1 與 NeoForge 1.21.1 上雲層不再遮住技能特效；搭配 Distant Horizons 時，角色不再於 Event Horizon 開場動畫中消失；修復 1.21.11 與 26.x 載入資源包（例如 Immersive Interface）失敗的問題；包含 1.9.3 的所有修復。

## 1.9.3

- 修復 Forge 1.20.1 上搭配 Distant Horizons 的畫面異常。
- 修復切換世界後無法使用 Ice Domain 招式的問題。
- 修復 Alastor Wand 顯示錯誤模型的問題。
- 新增 Ice Domain 的畫面操作指南。

## 1.9.0 與 1.8.x

- **1.9.0 — 新技能 #12：Ice Domain（第 2 頁）：** 展開半徑 160 格的冰晶圓頂，擁有專屬過場動畫與配樂，可停止或減緩敵人、投射物、天氣與粒子，結束後自動融化復原。附帶 **Frost Lance**（左鍵）、**Slash**（潛行 + 左鍵）與 **Frost Aura**（按住右鍵），並新增 **K** 選單 **Full / Lite** 特效品質切換、Fabric Loader `0.19.3+` 支援、強化 **Meteor Dive** 與新進度。
- **1.8.4：** 新增 **Alastor Wand** 外觀、將 **K** 選單重製為 4 個分頁（**Client**、**Server**、**Terrain**、**Skills**）、重製 **Hollow Purple**，並新增 Block Wings 自動防禦與過場展翼開關。
- **1.8.2–1.8.3：** 發佈官方附屬模組 **[God Wand: Touhou Little Maid Compat](https://www.curseforge.com/minecraft/mc-mods/god-wand-touhou-little-maid-compat)**（Forge 1.20.1 與 NeoForge 1.21.1），最佳化多人與光影效能，支援 Block Dominion 控制器操作，並加強 Spatial Path 阻擋苦力怕、守護者與伏守者攻擊。
- **1.8.0–1.8.1：** 新增 **Sword Rain**（最多 1,200 把黃金靈劍與 **開天** 終結技）、**徒手（Fist）** 施法外觀、**Sky Pillar**、**Block Wings** 與 `/godwand config` 指令。
- **社群：** 加入 [Discord](https://discord.gg/YdGpmXz7zu) 或前往 [hyisnoob.featurebase.app](https://hyisnoob.featurebase.app) 提交並投票新點子。

[查看完整更新日誌](https://github.com/HyIsNoob/god-wand/blob/main/CHANGELOG.md)。
