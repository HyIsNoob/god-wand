---
title: 'Client settings'
---

[Open the configuration builder](/server/config-builder).

Most options are also in the in-game settings menu (**K**). The **Cutscenes** switch in **K** toggles all skill cutscenes at once.

- `enumaCamera` (`true`) — Cinematic camera for Enuma Elish.
- `kiCutscene` (`true`) — Radiant Ki cutscenes (Silver Sense and World Sphere).
- `instinctCamera` (`0`) — View during Silver Sense: `0` third person, `1` first person.
- `instinctStepUp` (`true`) — Walk straight up one-block ledges during Silver Sense.
- `wandSkin`: default `"AUTO"`, values `AUTO` | `DEFAULT` | `AQUA_HEARTIA` | `SHADOW_BLADE` | `SILENT_WITCH` | `COMMAND_STAFF` | `ALASTOR_WAND` | `EA` | `FIST` (bare-hand casting across all 15 skills) — Wand Model.
- `liteVfx`: default `false` — **VFX Quality** (`false` = Full, `true` = Lite): lighter effects for higher FPS.
- `postEffects`: default `true` — Post Shaders.
- `impactFrames`: default `true` — Impact Frames.
- `cameraFov`: default `true` — Dynamic FOV.
- `skyBlackout`: default `true` — Sky Blackout.
- `targetMarker`: default `true` — Target Marker.
- `atomicCutscene`, `fugaCutscene`, `gateCutscene`, `swordCutscene`, `iceCutscene`, `purpleCutscene`, `crimsonCutscene`: default `true` — Per-skill cutscene toggles in `config/godwand-client.json` (`crimsonCutscene` is **Crimson Shrine camera** in **K**).
- `cleaveShoulder`, `crimsonShoulder` *(New in 1.10.0)*: default `true` — **Cleave camera** and **World Slash camera** over-the-shoulder angles in **K**.
- `iceMoveCameras`: default `true` — Short framing camera shots for Ice Domain moves (Frost Lance, Slash, Frost Aura).
- `blueRedThirdPerson`: default `false` — Purple: Third Person (auto third-person while casting Blue, Red, or Hollow Purple).
- `soundVolume`: default `1.0` (`0.0` to `1.0`) — Skill Sounds volume (mod sounds only).
- `domainBgmVolume` *(New in 1.10.0)*: default `1.0` (`0.0` to `1.0`) — **Domain BGM** slider for Event Horizon and Crimson Shrine music (`0.0` mutes the music while keeping sound effects).
- `skillHud`: default `true` — Skill HUD (crosshair rings, cooldowns, and Block Dominion block counter).
- `dominionGuide`: default `true` — Controls Guide (compact bottom-left guide for Block Dominion, Purple, Ice Domain, and Crimson Shrine, independent from `skillHud`).
- `dominionWingPerch`: default `true` — Idle Hover Perch (`true` = foot platform + furled wings while hovering still; `false` = full-size active wingbeats with no platform).
- `dominionAutoDefense`: default `true` — Wings Auto-Defense (`true` = orbiting/wing blocks automatically parry hits and block projectiles; `false` = keep wings intact).
- `dominionCutsceneWings`: default `false` — Cutscene Wings (keeps active Block Wings spread upright behind you during skill cutscenes).
- `bareHand`: default `true` — Bare Hand (first-person bare hand for Purple and Fuga).
- `redRecoil`: default `true` — Red Recoil (charged Red pushes you backward).
- `cameraShake`: default `1.0` (`0.0` to `1.0`) — Camera Shake intensity.
- `bloomStrength`: default `0.85` (`0.0` to `1.5`) — Bloom Strength.
- `bloomDownsample`: default `4` (`2` to `8`, JSON only) — Bloom quality step (higher = better FPS).
