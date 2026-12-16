---
title: 'Client settings'
---

[Open the configuration builder](/server/config-builder).

Most options are also in the in-game settings menu (**K**). The **Cutscenes** switch in the K menu toggles `atomicCutscene`, `fugaCutscene`, `gateCutscene`, `swordCutscene`, `iceCutscene`, and `purpleCutscene` all at once.

- `wandSkin`: default `"AUTO"`, values `AUTO` | `DEFAULT` | `AQUA_HEARTIA` | `SHADOW_BLADE` | `SILENT_WITCH` | `COMMAND_STAFF` | `ALASTOR_WAND` | `FIST` (bare-hand casting across all 12 skills) - Wand Model.
- `liteVfx` [New in 1.9.0]: default `false`, range `boolean` - **VFX Quality** (`false` = Full, `true` = Lite): lighter shaders and reduced frozen particle density for smoother FPS.
- `postEffects`: default `true`, range `boolean` - Post Shaders.
- `impactFrames`: default `true`, range `boolean` - Impact Frames.
- `cameraFov`: default `true`, range `boolean` - Dynamic FOV.
- `skyBlackout`: default `true`, range `boolean` - Sky Blackout.
- `targetMarker`: default `true`, range `boolean` - Target Marker.
- `atomicCutscene`: default `true`, range `boolean` - I am Atomic cutscene (JSON per-skill switch).
- `fugaCutscene`: default `true`, range `boolean` - Fuga cutscene (JSON per-skill switch).
- `gateCutscene`: default `true`, range `boolean` - Silent Gate cutscene (JSON per-skill switch).
- `swordCutscene` [New in 1.8.0]: default `true`, range `boolean` - Sword Rain cutscene (JSON per-skill switch).
- `iceCutscene` [New in 1.9.0]: default `true`, range `boolean` - Ice Domain cutscene (JSON per-skill switch).
- `iceMoveCameras` [New in 1.9.0]: default `true`, range `boolean` - Short framing camera shots for Ice Domain moves (Frost Lance, Slash, Frost Aura).
- `blueRedThirdPerson`: default `false`, range `boolean` - Purple: Third Person (auto third-person while casting Blue, Red, or Hollow Purple).
- `purpleCutscene`: default `true`, range `boolean` - Purple cutscene (JSON per-skill switch).
- `soundVolume`: default `1.0`, range `0.0` to `1.0` - Skill Sounds volume slider (mod sounds only).
- `domainBgmVolume` [New in 1.10.0]: default `1.0`, range `0.0` to `1.0` - **Domain BGM** slider for the Event Horizon and Crimson Shrine music. `0.0` mutes the music and keeps the sound effects.
- `skillHud`: default `true`, range `boolean` - Skill HUD (Blue/Red crosshair rings and Block Dominion block counter).
- `dominionGuide`: default `true`, range `boolean` - Controls Guide (compact Block Dominion and Purple controls guide in the bottom-left corner, independent from `skillHud`).
- `dominionWingPerch`: default `true`, range `boolean` - Idle Hover Perch (ON = foot platform + furled wings while hovering still; OFF = full-size active wingbeats with no foot platform).
- `dominionAutoDefense`: default `true`, range `boolean` - Wings Auto-Defense (ON = orbiting/wing blocks automatically break off to parry hits and intercept projectiles; OFF = preserve wings intact).
- `dominionCutsceneWings`: default `false`, range `boolean` - Cutscene Wings (keeps active Block Wings spread upright behind you during all skill cutscenes).
- `bareHand`: default `true`, range `boolean` - Bare Hand (first-person bare hand for Purple and Fuga).
- `redRecoil`: default `true`, range `boolean` - Red Recoil (charged Red pushes shooter backward).
- `cameraShake`: default `1.0`, range `0.0` to `1.0` - Camera Shake intensity.
- `bloomStrength`: default `0.85`, range `0.0` to `1.5` - Bloom Strength.
- `bloomDownsample`: default `4`, range `2` to `8` (int) - JSON only; bloom quality step (8 for higher FPS).
