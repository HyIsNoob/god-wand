---
title: '客戶端設定'
---

[開啟配置產生器](/server/config-builder)。

大多數選項都能在遊戲內按 **K** 調整。**K** 選單中的 **Cutscenes** 開關可一次切換所有技能過場動畫。

- `enumaCamera` (`true`) — Enuma Elish 電影視角。
- `kiCutscene` (`true`) — Radiant Ki 過場動畫（Silver Sense 與 World Sphere）。
- `instinctCamera` (`0`) — Silver Sense 期間的視角：`0` 第三人稱，`1` 第一人稱。
- `instinctStepUp` (`true`) — Silver Sense 期間直接走上一格高的方塊。
- `wandSkin`：預設 `"AUTO"`，可選 `AUTO` | `DEFAULT` | `AQUA_HEARTIA` | `SHADOW_BLADE` | `SILENT_WITCH` | `COMMAND_STAFF` | `ALASTOR_WAND` | `EA` | `FIST`（全部 15 種技能皆可徒手施法）— 魔杖外觀。
- `liteVfx`：預設 `false` — **VFX 品質**（`false` = Full，`true` = Lite）：較輕量的特效以提升 FPS。
- `postEffects`：預設 `true` — 後製特效。
- `impactFrames`：預設 `true` — 衝擊幀（黑白張力畫面）。
- `cameraFov`：預設 `true` — 動態視野（FOV）。
- `skyBlackout`：預設 `true` — 施放大招時天空轉暗。
- `targetMarker`：預設 `true` — 目標標記。
- `atomicCutscene`、`fugaCutscene`、`gateCutscene`、`swordCutscene`、`iceCutscene`、`purpleCutscene`、`crimsonCutscene`：預設 `true` — `config/godwand-client.json` 中的個別技能過場開關（`crimsonCutscene` 對應 **K** 中的 **Crimson Shrine camera**）。
- `cleaveShoulder`、`crimsonShoulder`（1.10.0 新增）：預設 `true` — **K** 中的 **Cleave camera** 與 **World Slash camera** 過肩鏡頭。
- `iceMoveCameras`：預設 `true` — Ice Domain 招式（Frost Lance、Slash、Frost Aura）的短鏡頭運鏡。
- `blueRedThirdPerson`：預設 `false` — 施放 Blue、Red 或 Hollow Purple 時自動切換第三人稱。
- `soundVolume`：預設 `1.0`（`0.0` 至 `1.0`）— 技能音效音量（僅限本模組）。
- `domainBgmVolume`（1.10.0 新增）：預設 `1.0`（`0.0` 至 `1.0`）— Event Horizon 與 Crimson Shrine 音樂的 **Domain BGM** 滑桿（`0.0` 靜音音樂並保留音效）。
- `skillHud`：預設 `true` — 技能 HUD（準心環、冷卻與 Block Dominion 方塊計數）。
- `dominionGuide`：預設 `true` — 左下角精簡操作指南（涵蓋 Block Dominion、Purple、Ice Domain 與 Crimson Shrine，獨立於 `skillHud`）。
- `dominionWingPerch`：預設 `true` — 靜止懸停腳台（`true` = 懸停時出現腳台並收翼；`false` = 持續展翼拍打、無腳台）。
- `dominionAutoDefense`：預設 `true` — 方塊之翼自動防禦（`true` = 環繞／羽翼方塊自動抵擋攻擊與投射物；`false` = 保持雙翼完整）。
- `dominionCutsceneWings`：預設 `false` — 過場動畫中保持展開的 Block Wings 顯示在身後。
- `bareHand`：預設 `true` — 使用 Purple 與 Fuga 時第一人稱顯示徒手。
- `redRecoil`：預設 `true` — 滿蓄 Red 發射時的後座力。
- `cameraShake`：預設 `1.0`（`0.0` 至 `1.0`）— 鏡頭震動強度。
- `bloomStrength`：預設 `0.85`（`0.0` 至 `1.5`）— 輝光（Bloom）強度。
- `bloomDownsample`：預設 `4`（`2` 至 `8`，僅 JSON）— 輝光降採樣等級（數值越高 FPS 越高）。
