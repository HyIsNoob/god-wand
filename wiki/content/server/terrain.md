---
title: 'Terrain configuration'
---

Merge the selected keys below into config/godwand-server.json, then restart the world/server. K is the client graphics menu; server terrain settings are configured in the JSON file. These values are controlled by the server in multiplayer.

| Skill          | Setting                      | Effect when false                                                                                                                                                                                  |
| -------------- | ---------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 1/2            | Existing spatial restoration | Keep their existing temporary displacement/restoration behavior                                                                                                                                    |
| 3 Earth Drill  | earthDrillBlockLift          | No blocks gathered from the world                                                                                                                                                                  |
| 3 Earth Drill  | earthDrillTerrainDamage      | No permanent drill crater/lava or placing flung blocks; lifted originals are restored                                                                                                              |
| 4 Supernova    | supernovaBlockLift           | No terrain peeled into the core                                                                                                                                                                    |
| 4 Supernova    | supernovaTerrainDamage       | Explosion does not carve a crater; any peeled originals are restored at detonation                                                                                                                 |
| 5 Stone Cannon | stoneCannonTerrainDamage     | Projectile impact does not excavate blocks                                                                                                                                                         |
| 6 Atomic       | atomicTerrainDamage          | No block removal; damage and cinematic remain                                                                                                                                                      |
| 7 Fuga         | fugaTerrainDamage            | Disables crater, rock spires and ground scorching. Entity damage and cinematic remain available. fugaTerrainRadius (default 48, max 64) caps all harmful gameplay effects around the impact column |
| 8 Silent Gate  | gateTerrainDamage            | Beams no longer dig craters. gateCraterRadius (default 3, 0–6) sets the crater size when it is on. Damage and cinematic remain                                                                     |

In 1.4.4, fugaTerrainRadius is the maximum horizontal distance from the impact column for block changes, entity damage, shockwave and slowness. A value of 23 confines these effects to that radius. A value of 0 disables them. The projectile can still fly up to 160 blocks before landing. The cinematic and expanding heat aura keep their visual size. Fuga no longer places vanilla fire blocks that could spread past the boundary.

For a multiplayer server, edit the server installation's config/godwand-server.json and restart the server. Each client's file controls its own single-player worlds. fugaTerrainDamage=false disables Fuga's block changes. Entity damage and burning are configured independently using the options below.

| Setting                       | Default | Effect                                                                                                        |
| ----------------------------- | ------- | ------------------------------------------------------------------------------------------------------------- |
| fugaDamage                    | 9999    | Main blast damage, scaled by damageMultiplier. Set 0 to disable direct damage                                 |
| fugaShockwaveDamageMultiplier | 0.08    | Shockwave damage equals fugaDamage times this value times damageMultiplier. Set 0 to disable shockwave damage |
| fugaIgniteEntities            | true    | Set false to stop Fuga from setting targets on fire                                                           |
| fugaShockwaveKnockback        | true    | Set false to disable the shockwave's push                                                                     |
| fugaSlowness                  | true    | Set false to disable slowness under the falling sphere                                                        |

For an entirely harmless cinematic, merge these keys into the server config and restart the server.

```json
{
  "fugaTerrainDamage": false,
  "fugaDamage": 0,
  "fugaShockwaveDamageMultiplier": 0,
  "fugaIgniteEntities": false,
  "fugaShockwaveKnockback": false,
  "fugaSlowness": false
}
```

Defaults remain true to retain the existing destructive spell style. Set lift=false and terrainDamage=false for pure entity damage with no skill 3/4 terrain movement. Set lift=true and terrainDamage=false for reversible block effects. Set both true for the original destructive behavior. Lift=false with damage=true still allows the explosion/crater to destroy blocks.

In 1.3.5, Atomic targets terrain down to 16 blocks below the cast origin, leveling higher terrain before deepening lower ground. Clearing stops when the light column begins retracting; expensive blocks or unloaded chunks may leave depth unfinished. The visible beam still extends 30 blocks below the origin. Setting atomicTerrainDamage=false still prevents all of its block removal. Atomic 1.3.2 clears all removable fluids, including source/flowing water and lava, underwater plants and waterlogged blocks. In 1.3.3, atomicTerrainRadius is a direct maximum radius (default 98 blocks), capped by the visible expanding column. Columns become eligible in circular distance order as the beam expands; removal then prioritizes higher terrain. Existing config values, visuals and entity damage are unchanged. Containers and other removable block entities are destroyed. The caster pedestal, unbreakable blocks and active spatial spell positions remain protected. Unloaded chunks are skipped. Fluids outside the crater can still flow back into it naturally.

Presets: presets/preserve-terrain.json disables terrain movement for 3/4 and permanent destruction for 3/4/5/6/7. presets/reversible-block-effects.json retains temporary lift for 3/4 while disabling permanent destruction for 3/4/5/6/7. Merge these keys rather than replacing custom damage/cooldown settings.

Reversible lift temporarily removes real blocks and restores original states/NBT using the existing persisted spatial journal, including paired doors/plants/beds. For a build area where even temporary block movement is unwanted, disable the lift options too. Other mods' claims/protection systems have not been tested with this change.

## Config upgrades

On startup, valid older client/server JSON files gain any missing options automatically. Existing values and unknown keys are preserved; complete files are left untouched. Upgrades write a temporary file before replacing the original. Newly introduced options use their documented defaults, including terrain destruction enabled by default.

## Invalid config and restoration conflicts

An unreadable or malformed godwand-server.json now stops startup instead of enabling destructive defaults. The existing file is preserved; correct it before restarting. Missing files are still created with the documented defaults.

If a temporary spell's original position contains a newly placed conflicting block or container, the mod retains its saved original rather than overwriting that position. Clear the obstructing position to allow recovery. Existing bridge destinations are retained until the source can be reconciled.

Terrain planning and bounded server slices are described in [the terrain architecture](/development/terrain-architecture). Atomic stops clearing before its column starts shrinking, even if some terrain remains. Large or expensive casts can leave a smaller crater so terrain removal never continues after the cutscene; visual density is unchanged.
