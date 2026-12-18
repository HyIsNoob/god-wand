---
title: 'Purple'
---

Two orbs, one in each hand:

- **Blue (hold left-click):** Gravity orb 8 blocks along your aim with momentum. Pulls mobs in within `bluePullRadius` (8 blocks), deals `blueCoreDamage` (20) every 5 ticks (0.25 s) within its 3-block core, and eats loose terrain within `blueEatRadius` (5 blocks, when terrain damage is on). Becomes **ready** after dealing `blueReadyDamage` (50) real damage (no overkill) or `blueReadyKills` (3) kills; the inner crosshair ring turns solid cyan. Letting go before ready makes it vanish. Letting go when ready throws it gently forward; it drifts to a stop and anchors for `blueAnchorTicks` (8 s / 160 ticks). At the `blueChargeTicks` (8 s / 160 ticks) limit, a ready Blue anchors automatically while an unready one vanishes. Cooldown: `blueCooldownTicks` (3 s / 60 ticks), starting when Blue disappears.
- **Red (hold right-click):** Charges to full in `redChargeTicks` (2.5 s / 50 ticks); outer crosshair ring fills clockwise and flashes when full. Keep holding as long as desired (tap < 0.3 s or sneak cancels with no cooldown). Release to fire: flies 3 blocks/tick up to `redRange` (100 blocks), carves a `redTunnelRadius` (2 blocks) tunnel, deals up to `redDamage` (500, scaled 20%-100% by charge) with a 3-tick hit-stop before knockback, and detonates into a `redCraterRadius` (5 blocks) crater on ground or at max range. Full Red kicks shooter back (`redRecoil`). Cooldown: `redCooldownTicks` (4 s / 80 ticks), starting when fired.
- **Full Purple:** A fully charged Red (unless `purpleNeedsFullRed: false`) hitting a ready Blue. A ready Blue reaches out `purpleAssist` (2) extra blocks to catch a passing Red. Plays the Purple cutscene, rises 16 blocks, and detonates: erases a sphere of radius `purpleRadius` (48 blocks), stains the crater violet, and deals `purpleDamage` (9,999) within 1.5x radius (72 blocks). Works across players (Player A's Blue + Player B's Red). Locks both Blue and Red for `purpleCooldownTicks` (60 s / 1200 ticks).
- **Small Purple:** Any other Red into a Blue (unready Blue or partial Red). No cutscene; explodes on the spot after 2.5 s (50 ticks). Crater size and damage grow with how charged the Blue was (0.4-0.8 factor, scaled by `smallPurpleStrength`). Disable with `smallPurple: false`. Quick combo: fire Red, then summon Blue right in its path. Locks both Blue and Red for 1/4 of `purpleCooldownTicks` (15 s / 300 ticks).
- **Hollow Purple (hold both buttons):** Hold left-click and right-click together. Two orbs rush straight in (meet at 0.9 s / 18 ticks, unlocking early partial-charge firing from 40% to 100% power) and reach full charge with a ready ring + chime at 2.5 s (50 ticks). Look around freely in a two-handed clasped pose (switches to third person automatically when `blueRedThirdPerson` is on); release either button after 0.9 s to fire straight ahead up to 2.0 blocks/tick for up to 120 blocks, carving up to a 5-block tunnel and dealing `purpleDamage * 0.2 * smallPurpleStrength` (1,999.8 at full charge). Releasing before 0.9 s cancels with no cooldown. Pressing both buttons within 0.3 s (6 ticks input grace) never flashes Blue or Red alone. Locks both Blue and Red for 1/4 of `purpleCooldownTicks` (15 s / 300 ticks).
- **Cooldown HUD:** Shows `"Blue: 3s"` in blue, `"Red: 4s"` in red, or `"Purple: 15s"` in violet when Purple locked both.

## Purple Multiplayer (Player A's Blue + Player B's Red)

- Whose Purple: Full Purple = Both (both see cutscene) | Small Purple = Both
- Damage, kills, XP, drops: Full Purple = B (Red shooter) | Small Purple = B
- "Imaginary Mass" advancement (`purple`): Full Purple = No (awarded by Small Purple & Purple sphere) | Small Purple = A and B
- "Nah, I'd Win" advancement (`purple_kill`): Full Purple = A and B (on kill) | Small Purple = No
- Are A and B hurt: Full Purple = No | Small Purple = No
- Other players: Only with `pvp` on (both)
- Cooldown: Full Purple = Both locked 60 s | Small Purple = Both locked 15 s

## Event Horizon (New in 1.10.0)

- **Sneak + Right-click** with Purple opens a closed domain. After the opening cutscene, you and the enemies within 48 blocks around you (up to 40 blocks above and 16 below, so flying bosses overhead count too) are pulled into a private void room.
- Inside, enemies can't move, attack, use items or cast skills for `horizonDomainTicks` (20 s / 400 ticks). Keep using Blue, Red and Hollow Purple on them.
- The domain itself deals no damage (`horizonDamage` = 0 per second) and breaks no blocks. You are never held. Everyone returns to where they were when it ends, when you press **Sneak + Right-click** again, or if you die or leave.
- Cooldown: `horizonCooldownTicks` (90 s / 1800 ticks). Set **Domain BGM** in `K` for the music volume.
