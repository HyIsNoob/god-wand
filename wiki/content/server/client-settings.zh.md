---
title: '客戶端設定'
---

[開啟配置產生器](/server/config-builder)。

大多數選項也位於遊戲內設定選單中（**K**）。 **過場動畫**開關 K 選單切換 `atomicCutscene`, `fugaCutscene`, `gateCutscene`, `swordCutscene`, `iceCutscene`， 和 `purpleCutscene` 一下子。

- `wandSkin`: 預設 `"AUTO"`, 值 `AUTO` | `DEFAULT` | `AQUA_HEARTIA` | `SHADOW_BLADE` | `SILENT_WITCH` | `COMMAND_STAFF` | `ALASTOR_WAND` | `FIST` （徒手施展所有 12 種技能） - 魔杖模型。
- `liteVfx` [新在 1.9.0]: 預設 `false`， 範圍 `boolean` - **VFX 品質** (`false` = 滿​​， `true` = Lite）：更輕的著色器和降低的凍結粒子密度以實現更平滑 FPS。
- `postEffects`: 預設 `true`， 範圍 `boolean` - 後著色器。
- `impactFrames`: 預設 `true`， 範圍 `boolean` - 衝擊框架。
- `cameraFov`: 預設 `true`， 範圍 `boolean` - 動態的 FOV。
- `skyBlackout`: 預設 `true`， 範圍 `boolean` - 天空停電。
- `targetMarker`: 預設 `true`， 範圍 `boolean` - 目標標記。
- `atomicCutscene`: 預設 `true`， 範圍 `boolean` - I am Atomic 過場動畫（JSON 每個技能開關）。
- `fugaCutscene`: 預設 `true`， 範圍 `boolean` - Fuga 過場動畫（JSON 每個技能開關）。
- `gateCutscene`: 預設 `true`， 範圍 `boolean` - Silent Gate 過場動畫（JSON 每個技能開關）。
- `swordCutscene` [新在 1.8.0]: 預設 `true`， 範圍 `boolean` - Sword Rain 過場動畫（JSON 每個技能開關）。
- `iceCutscene` [新在 1.9.0]: 預設 `true`， 範圍 `boolean` - Ice Domain 過場動畫（JSON 每個技能開關）。
- `iceMoveCameras` [新在 1.9.0]: 預設 `true`， 範圍 `boolean` - 短幅相機拍攝 Ice Domain 移動（Frost Lance, Slash, Frost Aura）。
- `blueRedThirdPerson`: 預設 `false`， 範圍 `boolean` - Purple：第三人稱（在施放藍色、紅色或 Hollow Purple）。
- `purpleCutscene`: 預設 `true`， 範圍 `boolean` - Purple 過場動畫（JSON 每個技能開關）。
- `soundVolume`: 預設 `1.0`， 範圍 `0.0` 到 `1.0` - 技能聲音音量滑桿（僅限模組聲音）。
- `domainBgmVolume`（1.10.0 新增）: 預設 `1.0`，範圍 `0.0` 到 `1.0` - Event Horizon 與 Crimson Shrine 音樂的 **Domain BGM** 滑桿。`0.0` 會靜音音樂但保留音效。
- `skillHud`: 預設 `true`， 範圍 `boolean` - 技能 HUD （藍色的/Red 十字準線環和 Block Dominion 塊計數器）。
- `dominionGuide`: 預設 `true`， 範圍 `boolean` - 控制指南（緊湊 Block Dominion 和 Purple 控制指南位於左下角，獨立於 `skillHud`）。
- `dominionWingPerch`: 預設 `true`， 範圍 `boolean` - 閒置懸停鱸魚（ON = 腳踏平台 + 靜止盤旋時捲起的翅膀； OFF = 全尺寸主動翼拍，無腳踏平台）。
- `dominionAutoDefense`: 預設 `true`， 範圍 `boolean` - 翅膀自動防禦（ON /wing 方塊會自動斷裂以招架命中並攔截彈； OFF = 保持翅膀完好無損）。
- `dominionCutsceneWings`: 預設 `false`， 範圍 `boolean` - 過場動畫翅膀（保持活動狀態 Block Wings 在所有技能過場動畫中，在你身後直立展開）。
- `bareHand`: 預設 `true`， 範圍 `boolean` - 裸手（第一人稱裸手 Purple 和 Fuga）。
- `redRecoil`: 預設 `true`， 範圍 `boolean`
- `cameraShake`: 預設 `1.0`， 範圍 `0.0` 到 `1.0` - 相機震動強度。
- `bloomStrength`: 預設 `0.85`， 範圍 `0.0` 到 `1.5` - 綻放力量。
- `bloomDownsample`: 預設 `4`， 範圍 `2` 到 `8` （整數）- JSON 僅有的;綻放品質等級（8 表示更高 FPS）。
