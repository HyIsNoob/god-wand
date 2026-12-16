---
title: '發行說明'
---

## 1.10.0

- **新技能 #13：Crimson Shrine（第 2 頁）：** 按住右鍵施放 Rend 連斬，左鍵施放 Cleave，或同時按住兩鍵、蓄滿後放開施放 World Slash。潛行 + 右鍵展開神社，一個充滿斬擊的巨大開放領域。
- **新領域：Event Horizon（Purple）：** 潛行 + 右鍵把附近的敵人拉進封閉的虛空，讓它們無法移動或反擊。再用 Blue、Red 或 Hollow Purple 收尾。
- **領域音樂：** 兩個領域都有專屬過場動畫與音樂。在 `K` 中調整 **Domain BGM**（0% 會保留音效）。
- **方塊之翼最高速度：** 在 `K` 新增 **Wing Max Speed**（`20–100 blocks/s`）滑桿，並更新 Crimson Shrine 模型。
- 26.3 上 Purple 與 Ice Domain 的 **Lite 模式更流暢**，並包含 1.9.3 的所有修復。
- Forge 1.20.1 與 NeoForge 1.21.1 上雲層不再遮住技能特效；搭配 Distant Horizons 時，角色不再於 Event Horizon 開場動畫中消失；修復 1.21.11 與 26.x 搭配介面資源包（例如 Immersive Interface）時載入失敗的問題。

## 1.9.3

- 修復 Forge 1.20.1 上與 Distant Horizons 一起使用時的畫面錯誤。
- 修復切換世界後無法使用 Ice Domain 招式的問題。
- 修復 Alastor Wand 顯示錯誤模型的問題。
- 新增 Ice Domain 的畫面操作指南。

## 1.9.0 和 1.8.x

- **1.9.0 — 新技能#12： Ice Domain （第 2 頁）：** 展開一個 160 個水晶圓頂，擁有自己的過場動畫、配樂和循環氛圍。 **Time Dome** 內（`iceTimeScale` 預設 `0.0` 全時停止，可調 `0.0-1.0` 住在 `K` -> 伺服器）、小怪、其他玩家（移動+轉彎）、箭頭、投擲的彈頭、雨/snow, 和粒子（FIFO-上限為 `600` 滿的 / `200` Lite）凍結或爬行，而持有的目標會因冰藍色而顫抖，垂死的小怪乾淨利落地完成死亡，並且不死生物不會在領域的夜空下燃燒。預設包括可在域內和域外使用的三種戰鬥動作（`iceMovesWithoutDomain: true`）：**Frost Lance**（`LMB`), **Slash**（`Sneak + LMB`）， 和 **Frost Aura**（`Hold RMB`），加上結束時安全崩潰並平滑解凍回原始塊（`Sneak + RMB` 提早結束）。新增 18 個伺服器配置鍵（`ice*`), 3 個客戶端金鑰 (`liteVfx`, `iceCutscene`, `iceMoveCameras`), 和 **公共插件 API v3**。
- **1.9.0 — VFX 品質 (`Full` / `Lite`), Fabric 裝載機 >=0.19.3 & 修復：** 新增即時 **VFX 品質 (`Full` / `Lite`）** 在 `K` -> 客戶端（`liteVfx`) 加 GPU 靜態快取和預算伺服器凍結佇列；降低 Fabric 裝載機要求 `1.21.11`, `26.1.2`， 和 `26.3` 到 `>=0.19.3` （問題 #9）；增強 **流星俯衝** 傷害和安全著陸，擴展模組 Boss 和多部分碰撞箱支持，保存水**Sword Rain** 彈坑及改進 PvP Sword Rain 與 Block Dominion 屏蔽，澄清 Hollow Nuke & Block Dominion 指南和固定 Hollow Purple的黑暗漩渦沃羅諾伊廣場和重生問題，箭頭/snowball 慢速時間、陡峭山峰下的動量和近相機能見度 Ice Domain 地面板材切割， 1.20.1 過場動畫 HUD & Slash 劍的可見度，以及 Supernova 有創造力的/totem 檢查。
- **1.8.4 亮點：** 已新增 **Alastor Wand** 皮膚 （`ALASTOR_WAND`), 4 個選項卡 `K` 即時配置螢幕 OP 4 級伺服器同步和插件設置， Hollow Purple 大修（部分裝藥發射、120b 光束、暗渦流 VFX，雙手緊握姿勢），以及 `dominionAutoDefense` / `dominionCutsceneWings` 切換。
- **1.8.3 伴侶 Sword Rain & Silent Gate 奇偶校驗：** 實體/companion 演員陣容（包括 Touhou Little Maid 當在插件設定中啟用地形傷害時）現在會造成完整的玩家規模傷害 Sword Rain 破壞（雨坑、主開天坑+160格裂痕+地面灼燒、以及兩側葉片）及全 Silent Gate 使用伺服器的時間預算火山口隊列的彈幕+火山口半徑。
- **1.8.2 官方插件 — God Wand: Touhou Little Maid 相容：** 發佈於 CurseForge （`https://www.curseforge.com/minecraft/mc-mods/god-wand-touhou-little-maid-compat`） 為了 Forge 1.20.1 & NeoForge 1.21.1 （需要 God Wand 1.8.1+ 和 Touhou Little Maid）。
- **1.8.2 多人遊戲和著色器效能：** 時間預算伺服器雕刻和隔離的每播客戶端快取使重疊 **Sword Rain**, **Fuga**， 和 **Supernova** 在專用伺服器和著色器套件上投射更平滑； Fuga 區塊在並發演員表中進行引用計數，並且活動演員表會同步到在演員表中到達的玩家。
- **1.8.2 Spatial Path 「無限」和安全著陸：** Spatial Path 現在可以化解附近的苦力怕，阻擋來自守護者、遠古守護者、苦力怕和守望者（包括音爆）的傳入攻擊，並在掉落時停止在你腳下雕刻著陸塊。
- **1.8.2 Block Dominion 控制器、Wingbeats 和修復：** 完全控制器模組支援（Controlify /可控）具有更寬的雙擊時序；當空閒懸停棲息關閉時，更強的主動翼拍和同步垂直身體擺動；固定第二層頭皮/hat （3D 皮膚層）所有版本的對齊；抑製香草鞘翅滑行 Block Wings, Sky Pillar和過場動畫；固定的 Sky Pillar API 彈/companion 規則。
- **1.8.1 拳頭（徒手）魔杖風格& `/godwand config` 指令：** 赤手施放全部 12 種技能，同時保持魔杖在物品欄中可見（`wandSkin: "FIST"`）；居住 OP 4級 `/godwand config` 切換/reload 無需重新啟動；閒置懸停棲息和主動振翅（`dominionWingPerch`）；選修的 `blockDominionAllowUnbreakable`; Purple 控制指南 HUD （`dominionGuide`）；龍蛋製作配方；和光滑 Iris/Oculus & 1.21.11 /26.x 著色器。
- **1.8.0 新技能#11 - Sword Rain （10萬次下載里程碑！）：**高達1,200把黃金靈劍，**開天**終結者與裂痕， Block Wings PvP 平衡 （`blockDominionWingMaxTicks`, `blockDominionLandingCooldown`），以及多頁技能輪。
- **Discord 與社群回饋板：** 加入 Discord： https://discord.gg/YdGpmXz7zu 或對新想法提出建議並投票 https://hyisnoob.featurebase.app.

[查看完整的上游變更日誌](https://github.com/HyIsNoob/god-wand/blob/main/CHANGELOG.md)。
