# God Wand 1.8.4

One wand with eleven skills: walk through mountains, pull enemies into a gravity orb, raise a drill, unleash Supernova, fire a stone projectile, hold **I am Atomic** until you choose to release, fire Fuga’s blazing arrow, open the **Silent Gate**, collide Blue and Red into **Purple**, command up to 48 orbiting blocks in **Block Dominion** to fly on sculpted block wings and drop in a Cataclysmic Meteor Dive, or darken the sky in **Sword Rain** to unleash 1,200 golden spirit swords and cleave the earth with **開天**.

[Wiki and guides](https://god-wand-wiki.vercel.app/) · [Suggest your ideas](https://hyisnoob.featurebase.app) · [CurseForge downloads](https://www.curseforge.com/minecraft/mc-mods/god-wand) · [Full mod description](DESCRIPTION.md) · [Changelog](CHANGELOG.md)

| Minecraft | Loader | Java | Installable file |
| --- | --- | --- | --- |
| 1.21.1 | Fabric + Fabric API | 21 | `godwand-fabric-1.8.4.jar` |
| 1.21.1 | NeoForge | 21 | `godwand-neoforge-1.8.4.jar` |
| 1.20.1 | Fabric + Fabric API | 17 | `godwand-fabric-1.20.1-1.8.4.jar` |
| 1.20.1 | Forge | 17 | `godwand-forge-1.20.1-1.8.4.jar` |
| 1.21.11 | Fabric + Fabric API | 21 | `godwand-fabric-1.21.11-1.8.4.jar` |
| 1.21.11 | NeoForge | 21 | `godwand-neoforge-1.21.11-1.8.4.jar` |
| 26.1.2 | Fabric + Fabric API | 25 | `godwand-fabric-26.1.2-1.8.4.jar` |
| 26.1.2 | NeoForge | 25 | `godwand-neoforge-26.1.2-1.8.4.jar` |
| 26.3 | Fabric + Fabric API | 25 | `godwand-fabric-26.3-1.8.4.jar` |
| 26.3 | NeoForge | 25 | `godwand-neoforge-26.3-1.8.4.jar` |

Install one God Wand jar matching your exact Minecraft version and loader. The mod is required on the client and server. For multiplayer, update God Wand on both the server and every player’s client.

## Skills and controls

Hold **V** with the wand to open the multi-page Skill Wheel (scroll, `< / >`, or `A`/`D`/`←`/`→`/`Tab` to switch pages; or bind **Next skill** / **Previous skill** in Controls). Press **K** (or open the mod's Config Screen via Mod Menu / Forge / NeoForge / Create) for the 4-tab configuration screen covering **Client** visuals & HUD, **Server** balance, **Terrain** rules, and **Skills** toggles/cooldowns with live OP Level 4 sync.

1. **Spatial Path:** toggle a temporary tunnel and Infinity shield (defuses nearby Creepers and blocks attacks from Guardians, Elder Guardians, Creepers, and Wardens including Sonic Boom, plus incoming projectiles). Tap Shift while active for a bridge made from nearby blocks.
2. **Singularity:** hold and release right-click to launch a gravity orb. Right-click again to collapse it early. Displaced terrain returns afterward (uses visual-only blocks when terrain damage is off).
3. **Earth Drill:** charge a drill of floating blocks and slam it into the ground (uses visual-only blocks when terrain damage is off).
4. **Supernova:** hold right-click for seven seconds to release a black hole and explosion.
5. **Stone Cannon:** charge and release a piercing stone projectile.
6. **I am Atomic:** hold through the buildup, ATOMIC pose and compression. The dark pause waits for you to release right-click, triggering the blast. Movement is locked and incoming damage is blocked during the cast. Esc/F5 skips its camera; skipping after detonation also restores movement.
7. **Fuga:** hold to form a fire arrow, aim while standing still, then release to fire. Releasing before the arrow is ready cancels. Toggle its camera in **K**.
8. **Silent Gate:** a giant magic circle opens the sky and a winged gate descends. Right-click to command it (or wait about seven seconds and it fires by itself): hundreds of circles rain beams on every monster around you and a golden beam finishes the strongest. Sneak while it forms to stop it. Toggle its camera in **K**.
9. **Purple:** hold left-click for **Blue** (gravity orb), hold right-click for **Red** (repulsive blast), fire a fully charged Red into a ready Blue to trigger **Hollow Nuke**, or hold both buttons to launch a purple sphere straight ahead. Includes an optional on-screen controls hint.
10. **Block Dominion:** **Shift + Left-click** to turn on and control up to 48 nearby blocks. Left-click a block to lift it, left-click air to pull up to 24 blocks from surrounding ground/walls/pillars, or left-click a mob to trap it in a mob-sized **Monolith Cage** (8 blocks) and skewer it with stone lances. **Double-tap Shift** (4+ blocks, mainhand or offhand) to raise a temporary **Sky Pillar** up to 48 blocks high (double-tap Shift again to stop or recall, **Space** to vault off, or **Double-tap Space** to launch straight into Block Wings). Right-click to fire a block or hold right-click for a rapid volley. **Double-tap Space** (6+ blocks) to form **Block Wings** with Hover/Glide (`Shift + Space`), Boost (`Ctrl` / `Space`), optional Active Wingbeats (`K` → Idle Hover Perch OFF), optional **Wings Auto-Defense** (`K` → toggle parries/projectile interception), high-speed flyby wing slashes, Orbital Volley (`Shift + RMB`), Hero Landing shockwave upheaval, and a 3-tier **Meteor Dive** (scattering wing blocks around the crater rim when terrain damage is enabled). Orbiting blocks also shield you and reflect projectiles back when Auto-Defense is on.
11. **Sword Rain *(Page 2)*:** Right-click to rise into a darkened night sky and summon up to **1,200 golden spirit swords**, aim and right-click again to unleash a storm of blades, and finish with **開天 (Heaven-Cleaving Blade)** carving craters and a blazing fissure. Respects ceilings and the Nether roof; sneak or press **Esc** while waiting to cancel early.

AUTO selects Aqua Heartia for skills 3/5, Shadow Blade for skill 6, Silent Witch Staff for skill 8, Command Staff *(Requested by PiuPiu2097)* for skill 10, and Eclipse for the others. **K** also supports manual model choice (including **Fist** bare-hand mode) and separate toggles for the skill HUD and controls guides.

## Terrain, commands and modpacks

[Balance settings](docs/BALANCE_CONFIG.md) cover per-skill/per-charge damage and cooldowns. All wand appearances deal 5 normal attack damage. The crafting recipe uses a **Dragon Egg** at the crown (`E D E / A N A / B R B` with Echo Shards, Dragon Egg, Amethyst Shards, Nether Star, Netherite Ingots, and Blaze Rod).

Permanent terrain changes are configurable in `config/godwand-server.json` or live in-game via `/godwand config` (OP Level 4: `terrainDamage`, `pvp`, `spellTargets`, `damageMultiplier`, `cooldownMultiplier`, `wingMaxSeconds`, `landingCooldown`, `allowUnbreakable`, `skill enable/disable`, `status`, `reload`). Use the [terrain guide and presets](docs/TERRAIN_CONFIG.md) for damage-only spells or reversible block movement. When terrain damage is disabled, **Singularity**, **Earth Drill**, and **Block Dominion** switch to visual-only / Safe Mode without modifying real world blocks.

The server config groups each skill's settings together and tidies older files automatically on load. Cutscene poses keep working with other animation mods such as Emotecraft, Better Combat and Not Enough Animations, and a public addon API (`net.godwand.api` / `net.godwand.api.client`) is available for companion and animation compatibility addons. Client graphics settings are in `config/godwand-client.json`. [Dedicated-server verification and limits](docs/DEDICATED_SERVER.md) describes what has actually been tested.

## Single-skill wands

Admins can hold a God Wand in their main hand and use `/godwand lock block_dominion` to restrict that wand to one skill. All skill names: `spatial_path`, `singularity`, `earth_drill`, `supernova`, `stone_cannon`, `atomic`, `fuga`, `silent_gate`, `purple`, `block_dominion`, `sword_rain`. Use `/godwand unlock` to restore skill selection.

The restriction stays on the item when saved, copied or traded. It does not change other wands. Commands require operator permission level 2 (`/godwand reset_cooldowns [players]` and `/godwand config ...` require level 4); finish or cancel casting before using them. Locked wands show their skill in the tooltip and do not open the skill wheel.

## Official Addons

* **[God Wand: Touhou Little Maid Compat](https://www.curseforge.com/minecraft/mc-mods/god-wand-touhou-little-maid-compat)** *(Forge 1.20.1 & NeoForge 1.21.1)* — Let your Touhou Little Maid wield a God Wand and cast spells to defend you with **Escalate**, **Chaos**, and **Follow wand** combat modes, chat bubbles, optional PvP retaliation, per-spell toggles, and terrain damage off by default. Requires God Wand **1.8.1+** and the matching Touhou Little Maid build.

## Build

All ten supported builds come from canonical `common/` sources plus explicit API adapters. One root command checks and collects every target. See [shared source ownership](docs/SHARED_SOURCES.md) before making changes.

Run from this repository root:

```powershell
# Build and check all ten variants, then collect their installable jars
.\gradlew.bat releaseJars

# Build only Fabric/NeoForge 1.21.1
.\gradlew.bat build

# Start Fabric 1.21.1 for manual testing
.\gradlew.bat :fabric:runClient
```

On Linux/macOS use `./gradlew`. Outputs from `releaseJars` are in `build/release/`. Install JDK 17, 21 and 25 for the complete matrix. The wrapper automatically selects the installed JDK 25 to run the build; this does not change the Java version needed to play each Minecraft version. See the development guide if Gradle cannot find an installed JDK.

See [development](docs/DEVELOPMENT.md) for individual builds and tests, and [shared-source ownership](docs/SHARED_SOURCES.md) for where to make changes. The root aggregate also invokes the Java 25 build for Fabric/NeoForge 26.1.2 and 26.3.

## Release status

1.8.3 gives companion/entity casts (such as **[God Wand: Touhou Little Maid Compat](https://www.curseforge.com/minecraft/mc-mods/god-wand-touhou-little-maid-compat)**) full player-parity terrain destruction and barrage scale on **Sword Rain** and **Silent Gate**, building on 1.8.2's performance, controller, Infinity, and skin-layer fixes. Update both server and clients together; see the [changelog](CHANGELOG.md) for details.

All ten version/loader targets pass automated build and test checks. See [boss compatibility and limits](docs/BOSS_COMPATIBILITY.md).

## License

* **Java source and Java compatibility adapters:** Licensed under the [MIT License](LICENSE).
* **Assets & Audio (`**/src/main/resources/assets/` and top-level `assets/`):** Custom sound effects (SFX), audio arrangements, visual assets, and mod branding are **All Rights Reserved**. Extracting or reusing these assets in standalone projects without explicit permission is prohibited.
* **Font:** The bundled *Bebas Neue* font retains its original [SIL Open Font License (OFL)](https://openfontlicense.org/).
* **Branding:** The MIT License does not grant permission to use the God Wand name, logos or official branding. Forks must use their own assets and branding and must not present themselves as official releases. Accurate references for compatibility or attribution are fine. See [LICENSE](LICENSE).
* **Distribution & Modpacks:**
  * **Modpacks:** Permitted, provided the modpack references the official CurseForge/Modrinth release and does not monetize this mod directly.
  * **Third-Party Re-uploads:** Standalone redistribution of compiled `.jar` files on third-party websites or mod platforms (CurseForge, Modrinth, 9Minecraft, etc.) without explicit permission is strictly prohibited.


These paths cover every loader/version module. Restrictions on bundled assets do not restrict the MIT permissions for Java code. Earlier published copies retain their applicable license grants. See [LICENSE](LICENSE) for the complete terms.

## Contributors

Thanks to [KingIronMan2011](https://github.com/KingIronMan2011) for build modernization, the Minecraft 26.1.2 port, Iris compatibility and bundled icon support ([#2](https://github.com/HyIsNoob/god-wand/pull/2), [#4](https://github.com/HyIsNoob/god-wand/pull/4), [#5](https://github.com/HyIsNoob/god-wand/pull/5), [#6](https://github.com/HyIsNoob/god-wand/pull/6)).
