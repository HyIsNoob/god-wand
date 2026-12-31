# Changelog

## [1.12.2]

- Flying with Silver Sense no longer throws you forward on take-off. Press Ctrl when you want the boost.
- Minecraft 1.21.11 on Fabric: Flash Step no longer crashes the game while you wear armor, and its body streaks show again.
- Minecraft 1.20.1: Flash Step no longer crashes the game with Sodium when a name tag shows above a player, for example with Essential.
- Fixed the Flash Step landing figure, streaks and Silver Sense afterimages showing in the wrong place on Fabric with Iris installed.
- Addons can now tell when someone is flying with Block Wings or Radiant Ki.
- Addons that used the old Block Wings flight checks need an update.
- Fixed a server crash when an Ice Domain move killed another Ice Domain user.
- Attacking while frozen by Ice Domain now breaks you out faster, as intended.
- Mobs no longer stay frozen or floating after Ice Domain or Monolith Cage when the world closes or you change dimension.
- You no longer rejoin weightless after quitting in mid-flight.

## [1.12.1]

- I am Atomic and Fuga now take two right-clicks instead of holding the button: one to start, one to fire.
- World Sphere: press Sneak while it gathers to cancel it.
- You now walk slowly, with a walking animation, while charging or firing Ki Wave.
- New server option `worldSlashUnbreakable` lets World Slash cut bedrock (off by default).
- Silver Sense stays active after a Nether or End portal.
- Silver Sense no longer carries you up to the ceiling in a flowing lava fall.
- Flying underwater no longer flips you into the swimming pose.
- You can step up from soul sand and mud.

## [1.12.0]

- New skill: **Radiant Ki**, on page two of the skill wheel.
- **Flash Step:** hold left-click to aim, release to teleport.
- **Ki Wave:** hold right-click to charge, release to fire a beam that breaks terrain.
- **Silver Sense:** press both buttons to dodge almost all damage, shrug off harmful effects, fly and walk up ledges. You slip out when you get buried. Boost straight down with Ctrl to strike the ground.
- **World Sphere:** press Sneak + right-click to gather a giant sphere, then right-click to throw it.
- Creating a world no longer crashes with some world generation mods (thanks to Somnath553).
- Ice Domain can't be cast again until it has finished closing, even with no cooldown set.
- Update the server and clients together.

## [1.11.2]

- Fly freely while Enuma Elish is ready, then fire whenever you want. Space goes up and Sneak goes down.
- To cancel Enuma Elish while it is ready, switch to another hotbar slot. Sneak still cancels it during the summoning.
- Bosses can no longer pull you out of the Enuma Elish cutscene.
- No fall damage after firing or cancelling Enuma Elish.
- Update the server and clients together.

## [1.11.1]

- Fixed the Enuma Elish cutscene, sword and camera jerking back and forth when the game or server runs slowly.
- Smoother landing after the shot, also in multiplayer.

## [1.11.0]

- Summon Ea with **Enuma Elish**. Right-click once to draw, aim when ready, then right-click again to fire.
- The blast also clears waterlogged blocks, barrels, hoppers, vaults and trial spawners. Chests and shulker boxes stay.
- New advancement for firing Enuma Elish.
- Choose Ea as your wand skin or rename a Netherite Sword in an anvil to display one of seven models.
- **Protect Teammates** is on by default for Minecraft teams and FTB Teams.
- Addons can now let companions cast Enuma Elish. Touhou Little Maid needs an updated compat addon.
- Fixed the aiming zoom of other mods, such as TACZ, not working on Fabric.
- Crimson Shrine no longer shows the wand in third person when bare hands are on.

## [1.10.6]

- Fixed Cataclysm bosses disappearing after Event Horizon.
- Fixed a false Block Dominion lock message when joining a world.

## [1.10.5]

- Fixed clouds showing through Supernova and the Crimson Shrine intro.
- Fixed a startup crash with Legends Mod on Forge 1.20.1.
- Improved Cleave, Rend and domain visuals on 1.21.11. Fixed the camera clipping into your head after Rend.
- Added German translations and updated the wand description to include all 13 spells.

## [1.10.4]

- Fixed Cleave and Rend turning the screen grey, Event Horizon freezing on an old frame, and mobs or surrounding blocks disappearing inside both domains in modpacks with Create or other stencil-enabled mods.
- Fixed Blue, Red, and Hollow Purple clashing with or vanishing behind Event Horizon when using shader packs on 1.21.11, 26.1.2, and 26.3.
- Fixed Hollow Purple staying stuck in midair forever when fired across very long distances or into unloaded chunks.

## [1.10.3]

- Event Horizon reaches much farther: 48 blocks around you, 40 above and 16 below. Withers and bosses from other mods are pulled in too.
- The opening cutscene no longer lets nearby mobs block your view of the caster.
- Fixed a grey band of clouds inside both domains with Embeddium/Sodium on Fast graphics.
- New optional **Primary / Secondary skill keys** in Controls: use them instead of Left/Right-click while holding the wand. Hold both for two-button skills.

## [1.10.2]

- Fixed clouds showing through Event Horizon and Crimson Shrine.
- Event Horizon now shatters on expiry without briefly exposing the bedrock floor.

## [1.10.1]

- Restored missing spell effects with shader packs and fixed wrong colors, stuck impact flashes, and black screens in the End.
- Fixed mobs vanishing inside Crimson Shrine and Event Horizon. Loyalty tridents return properly, and enemies stay frozen for five seconds after Event Horizon ends.
- Crimson Shrine can break End Crystals and cut into terrain more naturally. Chests, machines and the dragon egg remain protected.
- Fixed the experimental-world warning caused by Event Horizon and improved Block Wings compatibility with animation and camera add-ons.

## [1.10.0]

### New

- **New Skill — Crimson Shrine (Page 2):** Hold **Right-click** for a Rend combo, **Left-click** for Cleave, or hold **both** and release at full charge for World Slash. **Sneak + Right-click** opens the shrine, a huge open domain that fills the area with slashes. Press it again to close it.
- **New Domain — Event Horizon (Purple):** **Sneak + Right-click** with Purple pulls nearby enemies into a closed domain where they can't move or fight back. Finish them with Blue, Red or Hollow Purple. Press it again to return.
- Both domains have their own opening cutscene and music. Set **Domain BGM** in **K** to change the music volume (0% keeps the sound effects).

### Improved

- Added **Wing Max Speed** in **K** (`20–100 blocks/s`) to adjust Block Wings top flight speed.
- Updated the Crimson Shrine model so it looks solid and grounded from every angle.
- Smoother **VFX Quality: Lite** for Purple and Ice Domain on 26.3.
- Clouds no longer cover skill effects on Forge 1.20.1 and NeoForge 1.21.1.
- Your character no longer disappears from the Event Horizon cutscene with Distant Horizons.
- Fixed resource packs like Immersive Interface failing to load on 1.21.11, 26.1.2, and 26.3.
- Includes every fix from 1.9.3.

## [1.9.3]

- Fixed visual glitches with Distant Horizons on Forge 1.20.1.
- Fixed Ice Domain abilities becoming unusable after switching worlds.
- Fixed the Alastor Wand displaying the wrong model.
- Added an on-screen controls guide for Ice Domain.

## [1.9.2]

- Fixed crashes with Ultimate Time Stop, Telekinetic Essence and Five Celestial Pillars.
- Fixed occasional timeouts when joining servers on Forge 1.20.1.
- Sky Pillar no longer launches you or breaks apart at the top.
- Ice Domain now slows rain correctly with Ultimate Time Stop.
- Frost Aura effects are visible again in the Nether.

## [1.9.1] - Forge 1.20.1 only

- Fixed a startup crash when God Wand and Chrono API 1.0.4 were installed together.
- Ice Domain still hides rain inside the dome while time is stopped. Rain continues outside the dome and returns inside when the domain ends.

## [1.9.0]

### Added

- **New Skill — Ice Domain (Page 2):** Unfold a massive frozen dome with its own cutscene, soundtrack, and ambient audio:
  - **Time Dome (`Sneak + Right-click`):** Freezes or slows mobs, other players, arrows, thrown items, rain, snow, and particles inside the dome (you can adjust time speed anytime in **K**). When the domain ends, temporary frost melts cleanly back to normal.
  - **Frost Lance (`Left-click`):** Summons a giant ice lance from above that freezes surviving enemies.
  - **Slash (`Sneak + Left-click`):** Sweeps an ice blade in a wide 100-block arc, shattering frozen foes.
  - **Frost Aura (`Hold Right-click`):** Pulses freezing cold waves around you (works midair too).
  - *(All three moves can also be used outside the domain by default.)*
- **VFX Quality (`Full` / `Lite`):** Added a **Full / Lite** switch in **K** so lower-end PCs or heavy shader setups can run smoother in real time.
- **Addon Support & Settings:** Added Ice Domain balance and camera options to **K**, plus updated addon support for companion and animation mods.
- **New Advancements:** Added advancements for **Sword Rain** and **Ice Domain** (including Frost Lance, Slash, Frost Aura, and shattering frozen foes).

### Improved

- **Better FPS & Shader Performance:** Sped up Ice Domain's spread, thaw, and effects across the board.
- **Fabric Modpack Compatibility:** Lowered the required Fabric Loader version on Minecraft `1.21.11`, `26.1.2`, and `26.3` to `0.19.3+` (fixes modpacks like Adrenaline running `0.19.5`).
- **Meteor Dive & Safe Landings:** Significantly increased **Meteor Dive** impact damage across all tiers and stopped the ground-lifting wave on Meteor Dive and Hero Landing so players no longer get stuck in blocks on touchdown.
- **Stronger Skill Compatibility:** Expanded **Silent Gate**, **Sword Rain**, and wide-area spells to reliably hit modded mobs, multi-part bosses, and bosses with short hit immunity windows.
- **Hollow Nuke, Sword Rain & Block Dominion Polish:** Made the **Hollow Nuke** and **Block Dominion** bottom-left guides clearer, sped up **Supernova**'s crater carving while keeping worlds smooth, and made **Sword Rain** rain steadily onto PvP opponents so **Block Dominion** shields visibly deflect blades.

### Fixed

- **Hollow Purple Halo & Respawn:** Fixed Hollow Purple's dark vortex effect appearing as a square, and fixed the charged sphere getting stuck in front of your camera after dying mid-charge.
- **Slowed & Frozen Projectiles:** Fixed arrows and snowballs losing power, leaving odd trails, or disappearing near your camera when time is slowed or stopped.
- **Ice Domain Visual & Cutscene Fixes:** Fixed the HUD and held wand still showing during cutscenes on `1.20.1`, fixed the Slash sword disappearing inside an active domain, fixed the frozen ground layer cutting off halfway across steep mountains, and reduced distant ice flickering with shaders.
- **Skill Guide, Water & Survival Fixes:** Fixed **Block Dominion**'s controls guide lingering after switching skills, fixed **Sword Rain** leaving dry air pockets inside water, and fixed **Supernova** bypassing Creative Mode and Totems of Undying.

## [1.8.4]

### New & Improved

- **Alastor Wand Skin:** Added the new **Alastor Wand** model in the **K** settings menu.
- **Revamped In-Game Config Menu:** Expanded **K** into 4 tabs (**Client**, **Server**, **Terrain**, **Skills**) with Mod Menu / Forge / NeoForge / Create integration, live sync, and addon settings support.
- **Hollow Purple Overhaul:** Added partial-charge firing, ready cues, stronger beam & dark-vortex VFX, auto third-person support, and a two-handed clasped animation.
- **Block Wings Options & Meteor Dive:** Added **Wings Auto-Defense** and **Cutscene Wings** toggles in **K**, crater rim block scatter on **Meteor Dive**, and slightly faster steep-dive speed.

### Fixed

- **Block Wings & Cutscenes:** Fixed black screens from camera-blocking blocks, underwater boost flipping, and early cutscene escape locking Block Wings or leaving old poses active.
- **Meteor Dive:** Fixed dive tier and plunge animation lingering after releasing keys or slowing down.
- **Hollow Purple:** Fixed depth rendering over players/terrain, `0s` cooldown and recast visuals, first-person body overlap with YSM/First-Person Model, and third-person arm rotation with Shoulder Surfing.
- **Singularity:** Fixed visual-only blocks rendering pitch-black or clipping when terrain damage is off.

## [1.8.3]

### New & Improved

- **Companion Sword Rain & Silent Gate Parity:** Companions using God Wand (such as [God Wand: Touhou Little Maid Compat](https://www.curseforge.com/minecraft/mc-mods/god-wand-touhou-little-maid-compat) when terrain damage is enabled in addon settings) now unleash full player-scale **Sword Rain** destruction — rain craters, the main **開天** crater + 160-block fissure + ground scorching, and both flank blades with damage and craters — using the server's time-budgeted carving queue.
- **Full Silent Gate Companion Barrages:** Companion casts of **Silent Gate** now match the configured barrage duration and full crater radius via the budgeted crater queue.

### Fixed

- **Block Dominion Shot Airflow (1.21.11 / 26.1.2 / 26.3 & Shaders):** Fixed the golden aerodynamic air cone and wake around launched blocks detaching or firing sideways (especially with Iris shaders), and aligned Auto Mode muzzle streaks with the launched block.
- **Sword Rain Underwater & Pit Camera:** Aiming **Sword Rain** over oceans or water now targets the water surface, and the cutscene camera stays above water and clear of deep craters or pit walls.
- **Sword Rain Anime Censor Beat Under Shaders:** Fixed the close-up sword skewering sequence flashing blank solid white/black frames when playing with shader packs.
- **Sword Rain Flank Blades & Block Dominion HUD:** Flank giant blades stay anchored instead of sinking downward while craters finish carving underneath, and **Block Dominion** HUD/guides now hide cleanly during **Sword Rain** cutscenes.

## [1.8.2]

### New & Improved

- **Official Addon — [God Wand: Touhou Little Maid Compat](https://www.curseforge.com/minecraft/mc-mods/god-wand-touhou-little-maid-compat):** Give your Touhou Little Maid a God Wand to fight alongside you (**Forge 1.20.1** & **NeoForge 1.21.1**).
- **Stronger Active Wingbeats:** Turning off **Idle Hover Perch** in **K** now gives **Block Wings** bolder wingbeats with synchronized flight motion.
- **Spatial Path Infinity:** Now defuses nearby **Creepers** and blocks attacks from **Guardians**, **Elder Guardians**, **Creepers**, and **Wardens** (including **Sonic Boom**).
- **Controller Support:** **Block Dominion** (wings, Sky Pillar, cage, shots) now works smoothly with controller mods like Controlify and Controllable.

### Fixed

- **Multiplayer & Shader Performance:** Much smoother **Sword Rain**, **Fuga**, and **Supernova** when multiple players cast at once or with shaders; players joining mid-cast now see active **Fuga** effects properly.
- **3D Skin Layers / Head Alignment:** Fixed the outer head layer (hair/hat) shifting out of sync during **Block Dominion** and cutscene poses across all versions.
- **Elytra, Sky Pillar & Landings:** Stopped accidental Elytra gliding during Block Wings, Sky Pillar, and cutscenes; fixed sneaking on Sky Pillar edges; stopped Spatial Path from digging beneath you while falling.
- **Addon & Companion Fixes:** Improved spell terrain-damage rules, owner/ally protection, and knockback sync for companion addons.

## [1.8.1]

### New & Improved

- **Fist (Bare Hand) style:** Pick **Fist** in the settings menu (**K** → Wand Model) to cast every skill bare-handed while keeping the wand visible in your hotbar and inventory.
- **Active Wingbeats option:** Turn off **Idle Hover Perch** in **K** to keep **Block Wings** at full size with active flapping instead of shrinking into a hover platform.
- **In-game `/godwand config` commands (OP 4):** Change terrain damage, PvP, targeting, damage/cooldown multipliers, Block Wings limits, unbreakable block lifting, or enable/disable skills live without restarting.
- **Optional Bedrock lifting:** Enable `blockDominionAllowUnbreakable` (off by default) to lift and throw Bedrock and other unbreakable blocks in sandbox worlds.
- **Updated crafting recipe:** Crafting the God Wand now requires a **Dragon Egg** at the crown (`Echo Shards`, `Dragon Egg`, `Amethyst Shards`, `Nether Star`, `Netherite Ingots`, `Blaze Rod`).
- **Purple / Hollow Nuke HUD guide:** Added a compact controls hint while holding **Purple** mode so players can easily trigger **Hollow Nuke**.
- **Visual-only Singularity & Earth Drill:** When terrain destruction is turned off, both skills now summon temporary visual blocks so the full spectacle plays without breaking your world.
- **Addon & compatibility API:** Added a public API so external addons can cast God Wand skills from mobs/companions and integrate custom cameras or animations.

### Fixed

- **Smoother shaders & restored screen effects:**
  - Restored **Shattered Lens (glass break)**, **Anime Impact Frames**, **Glitch**, **Chromatic Aberration**, and **Block Dominion** screen effects while using Iris or Oculus shaderpacks.
  - Fixed **Purple (Blue / Red / Hollow Purple)** VFX stuttering with shaders on Minecraft **1.20.1 (Oculus)** and **1.21.1 (Iris)**, and fixed dark speckles on the bottom of **Fuga**'s falling fireball.
  - Restored full bloom, light shafts, impact frames, Hollow Purple blast effects, and Silent Gate's floating staff on **Minecraft 1.21.11, 26.1.2, and 26.3**.
- **Sword Rain polish:**
  - Respects solid ceilings (caves & the Nether roof) so your camera and hover height never clip into blocks.
  - Skipping the cutscene (**Esc** / **F5**) or finishing it now unlocks player movement immediately.
  - Fixed the **開天** finisher still damaging terrain when terrain destruction was turned off.
- **Block Dominion & Sky Pillar:**
  - Thrown blocks now shatter **End Crystals**, and the **Dragon Egg** can no longer be lifted or destroyed by blocks or craters.
  - Orbiting blocks no longer waste charges on damage you're already immune to (Fire Resistance, Water Breathing, Slow Falling, freezing immunity).
  - Fixed **Monolith Cage** spawning duplicate stone lances on the ground below.
  - **Sky Pillar** now works in the offhand, lets you sneak safely on top without slipping or Phantom knockback, and no longer collapses early while you stand on it.
  - Active **Block Dominion** and **Spatial Path** states now persist when rejoining a world or returning through the End exit portal.
- **Stability, cooldowns & HUD:**
  - Smoothed **Supernova** crater carving so huge blasts don't freeze weaker PCs or servers, and kept **Silent Gate**, **Sword Rain**, and **I am Atomic** animations smooth even when server TPS dips.
  - Switching hotbar slots mid-cast now properly triggers cooldowns instead of giving free cancels.
  - **Xaero's Minimap** and other third-party HUD overlays now hide cleanly during all cutscenes on every supported version.

## [1.8.0]

### New Skill: Sword Rain *(100K Downloads Milestone!)*

- **Skill #11 — Sword Rain (Page 2 of the Skill Wheel):** Thank you for **100,000 downloads**! Rise into a darkened night sky as portals open behind you and summon up to **1,200 golden spirit swords**, aim and right-click to unleash a storm of blades across the battlefield, and finish with **開天 (Heaven-Cleaving Blade)** — carving massive craters and a blazing fissure across the ground with its own soundtrack and cutscene.
- **Server & client options:** Adjust Sword Rain's cooldown, damage, blade count, range, targeting, and terrain destruction in the server config, or toggle its cutscene in the settings menu (**K**).

### New & Improved

- **Multi-page Skill Wheel:** The Skill Wheel now fits 10 skills per page — Page 1 holds skills 1–10 and Page 2 opens with **Sword Rain**. Switch pages with your scroll wheel, the `< / >` arrows in the center, or `A` / `D` / Arrow keys / `Tab`.
- **Block Wings PvP balance:** Slamming down with **Meteor Dive** or **Hero Landing** now starts Block Dominion's cooldown right away (can be toggled in server config), and server owners can also set a flight time limit for Block Wings so players can't stay in the sky forever.

### Fixed

- **Mac graphics fixes:** Fixed Purple effects being invisible and Fuga turning pure white on macOS.
- **Smoother Purple with shaders:** Improved frame rate during Purple cutscenes and movement when playing with shaderpacks.
- **3D Skin Layers compatibility:** Moved Block Wings slightly further off your back so 3D Skin Layers no longer clip or flicker through the wings.
- **Easier skill disabling for servers:** Disabling skills in the server config now recognizes regular names like `"I am Atomic"`, `"Block Dominion"`, or `"Sword Rain"` (not just internal IDs) and warns in the server log if a name is misspelled.

### Thanks

Huge thanks to everyone for helping **God Wand** reach **100K downloads**!
Got ideas or bug reports? Drop them at [hyisnoob.featurebase.app](https://hyisnoob.featurebase.app).

## [1.7.1]

### New & Improved

- **Command Staff** *(requested by PiuPiu2097)*: New wand skin with an animated Command Block — now the default for **Block Dominion** on **AUTO**.
- **Sky Pillar (`2x Shift`)**: Raise a temporary stone column up to **48 blocks** beneath you; `2x Shift` again to stop or recall, `Space` to vault off, or `2x Space` to launch straight into **Block Wings**.
- **Block Dominion polish**: Glowing edge-outline pulses (full 48/48 wings, shields, parries, Volley, Cage, Pillar), see-through blocks/shields in first person, grabbing blocks from walls & pillars, mob-scaled **Monolith Cage**, and auto-resuming flight after cutscenes.
- **Flat "I am Atomic" crater**: Clean circular crater floor with no central pillar and safe landing.

### Fixed

- **Nether & dimensions**: Fixed Hero Landing / Meteor Dive shockwaves in the Nether and caves, plus Nether/End portal transitions in Block Dominion.
- **Spatial Path & Silent Gate**: Blocked Phantoms and Evoker Fangs inside Spatial Path, allowed Spatial Bridge to step through grass/snow, and fixed gaps under Silent Gate.
- **Shaders & performance**: Fixed invisible Blue/Red/Purple effects with shaders or reloads, idle Block Wings FPS drops, NeoForge 1.21.11 / 26.1.2 camera alignment, and duplicate hands with **Punchy!**.
- **Combat & audio**: Removed name-tag immunity from `no_pets` (fixes invincible modded mobs/bosses; tamed pets and leashed mobs stay safe), polished skill switching/parry/PvP edge cases, and fixed Block Dominion surge audio playback.

### Thanks

Huge thanks to **Dao Dan Retzbach (Wendigo)**, **phoenixminecraft908**, **PiuPiu2097** *(Command Staff request)*, and all players across CurseForge, GitHub, and TikTok for the feedback, bug reports, and ideas!
Got ideas or bug reports? Drop them at [hyisnoob.featurebase.app](https://hyisnoob.featurebase.app).

## [1.7.0]

### New skill: Block Dominion

- **Take control of the blocks around you:** Press **Shift + Left-click** to turn Block Dominion on. Left-click a block to lift it into orbit around you, or left-click the air to pull up to 24 blocks out of the ground at once (up to 48 orbiting blocks by default).
- **Block Wings:** **Double-tap Space** while you have at least 6 blocks to turn them into wings. Press **Shift + Space** to switch between Hover and Glide, hold **Ctrl** or **Space** to boost, or **Shift + Right-click** to rain blocks down from the sky. Flying past mobs at high speed slashes right through them with your wings.
- **Hero Landing & Meteor Dive:** Touching down from flight sends a shockwave that throws nearby ground blocks up into the air before slamming them back down. Dive straight down from high up and your wings fold tighter as you build through three impact levels — all the way up to a huge volcanic **Cataclysm** crash.
- **Monolith Cage:** Left-click a mob (uses 8 blocks) to trap it in the air inside a stone cage, then skewer it from six sides with stone lances.
- **Block shots, volley & shield:** Right-click to fire a single block, or hold right-click for a rapid volley. Orbiting blocks also shield you from incoming hits and reflect projectiles back at the attacker — heavier hits break more blocks, and attacks stronger than your remaining blocks can break through your guard.
- **Safe Mode when terrain damage is off:** If terrain destruction is disabled on your server, Block Dominion won't break or steal blocks from builds. It summons temporary blocks instead, leaves no craters, and makes them vanish cleanly when turned off.

### Improvements

- **Controls guide & HUD:** Added a small block counter in the bottom-right and a simple controls guide in the bottom-left (below chat). You can hide or show either one separately in the settings menu (**K**).
- **Advancement & server options:** Added the **Sovereign of Stone** advancement, server settings for Block Dominion (damage, cooldown, max blocks, blast size, speed, and terrain damage), and `/godwand lock block_dominion`.
- **Multiplayer & shaders:** Nearby players now feel ground-slam and meteor shockwaves based on distance, and Block Dominion works smoothly with Iris, Oculus, and OptiFine shaderpacks.
- Includes all fixes and improvements from **1.6.3**.

## [1.6.3]

### Fixed

- With a shaderpack, Fuga and Silent Gate could lose parts of their effects (missing layers, Fuga's bridge gone) when the mod's post effects were switched off or failed to load.
- OptiFine shaders are now detected like Iris/Oculus shaderpacks.
- Spatial Path no longer loses sand, gravel and other falling blocks: they used to fall as the path closed behind you instead of returning to their place.
- Silent Gate is lighter on the CPU: its scene is built once per frame instead of once for each of its layers, so the barrage runs at a higher frame rate. It looks exactly the same.

## [1.6.2]

### Added

- Controller support: two new keybinds, **Next skill** and **Previous skill** (Options → Controls → Key Binds → God Wand). They are unbound by default; bind them to keys, or to gamepad buttons with a controller mod such as Controlify or Controllable. They skip skills the server has disabled and do nothing while the skill is locked.

### Fixed

- Blue can now be cast with a controller's attack button (Controllable).

## [1.6.1]

### Fixed

- Holding Blue, then pressing Red and letting go of both before the Purple shot formed, skipped Blue's cooldown.

## [1.6.0]

### Important: pets are now safe from spells

- By default, spells no longer hurt or push tamed animals, mobs with a name tag or mobs on a lead. Everything else is hit as before.
- Server owners can choose: protect pets (default), hit everything, or hit monsters only.

### New skill: Purple

- **Blue (hold left-click):** a gravity orb that follows your aim and crushes what it pulls in. Once it is ready, let go to throw it.
- **Red (hold right-click):** charge and release a red blast that blows enemies away and tunnels through terrain.
- **A fully charged Red into a ready Blue:** they merge into Purple, with its own cutscene, and a huge sphere erases everything in its path. Works across players.
- **Any other Red into a Blue:** a smaller Purple explodes on the spot.
- **Hold both buttons:** form a purple sphere in front of you and let go to fire it.
- Blue and Red each have their own cooldown, and the cooldown line names which one is cooling down. Purple puts both on cooldown.

### Improvements

- Advancements: one for each skill, plus a few for Blue, Red and Purple.
- One switch in the settings menu (K) turns all cutscenes off or on. Each cutscene still has its own switch.
- New in the settings menu (K): a volume slider for the mod's sounds, the Blue/Red rings around the crosshair, casting Purple and Fuga bare-handed, and an optional third-person view while casting Blue and Red.
- New server settings: one switch to turn off terrain damage for every skill, PvP on or off, and which creatures spells hit.
- Server owners can take skills out of the wand (`disabledSkills`, e.g. `["fuga", "atomic"]`): they disappear from the skill wheel and cannot be cast.

## [1.5.1]

### Fixed

- Silent Gate's floating wand no longer forces the rest of the world to draw early while it is on screen. This could make nearby creatures show up with the wrong look on some setups.

## [1.5.0]

### New skill: Silent Gate

- Raise the wand and a giant magic circle draws itself across the sky. A winged gate comes down through a crack in it, and when its doors open, hundreds of small magic circles fill the sky.
- Right-click to give the command (or wait a few seconds and the gate fires by itself): the circles rain beams of light on every monster around you, and a final golden beam finishes off the strongest one.
- Comes with its own cutscene. You can turn the cutscene off in the settings menu (K).

### Improvements

- Cutscene animations now keep working with other animation mods installed, such as Emotecraft, Better Combat and Not Enough Animations. Yes Steve Model players keep their model's own animations, and the cutscene still plays.
- The server settings file is shorter and easier to read: each skill's settings are grouped together and the level lists sit on one line. Your existing settings are kept and tidied automatically.
- New server settings for Silent Gate: cooldown, damage, which creatures it attacks, range, how long the attack lasts, how long the gate waits for your command, how many magic circles appear, and crater size (or no terrain damage at all).
- The "preserve terrain" presets now also stop Silent Gate from making craters.

### Fixed

- Includes all fixes from 1.4.1 to 1.4.4.

## [1.4.4]

### Fixed

- Fuga's configured radius now limits damage, shockwave, slowness and terrain changes around the impact. Its shockwave previously reached up to 230 blocks regardless of the radius setting.
- Fuga no longer places spreading fire blocks.

### Added

- Server options for Fuga shockwave damage, entity ignition, knockback and slowness. Visual effects remain fully available.

## [1.4.3]

### Fixed

- Fuga block damage is disabled by both terrain preservation presets. Reopening a single-player world now picks up changes to the server config.

## [1.4.2]

### Fixed

- Fixed a crash when opening the configuration menu on Minecraft 26.3 and 1.21.11 (Fabric and NeoForge).

## [1.4.1]

### Added

- New admin command `/godwand reset_cooldowns [players]` (operator level 4) clears every skill cooldown instantly.

### Fixed

- `/godwand lock fuga` now works: a wand can be locked to Fuga like the other skills.
- Fuga's cutscene, phoenix and meteor no longer vanish for players on servers with higher ping or a lagging server; the blast still happened, but the visuals were dropped.
- Mobs burning and dying in Fuga's blast are quieter, and stay quieter even when the cutscene is turned off or skipped.
- Fixed Fuga's arrow, phoenix, meteor and other mesh effects being invisible on Fabric for Minecraft 1.21.11.
- The God Wand recipe now unlocks in the recipe book on Minecraft 1.21.11 and 26.1.2 (its advancement failed to load and logged an error).

## [1.4.0]

### Added

- Fuga, the seventh skill: gather fire between your palms, draw a burning bow and release a fire arrow that turns into a gliding phoenix. When it hits, the phoenix rises into the sky, a blazing meteor falls and a pillar of fire erupts.
- Fuga has its own cutscene (you can turn it off in the settings) and its own soundtrack. Server owners can change its damage, cooldown and terrain destruction.
- Enemies caught under the falling meteor are slowed until it explodes.
- Simplified Chinese language.
- Builds for Minecraft 26.1.2 on Fabric and NeoForge.
- God Wand now shows its icon in the mod list.

### Changed

- Better compatibility with Iris and Oculus shaderpacks.
- Better performance when skills wipe out large groups of mobs: their experience drops are merged into fewer, larger orbs, and you still get the same amount of experience.
- Fuga's shockwaves now follow the ground over hills, walls and craters.
- Other sounds are quieter during Fuga's explosion, so the finale stays clear.
- Spatial Path and Stone Cannon messages are now translated, and the wand tooltip lists all seven skills.

### Fixed

- Spatial Path no longer destroys cushions and attached decorations.
- Fixed a camera glitch after visual effects reset on Minecraft 26.1.2.

## [1.3.5]

### Changed

- Replaced Atomic, Earth Drill and Supernova SFX with the owner-provided CC0-only mixes.
- Updated the second impact frame with the owner-created Filmora image.
- Improved Atomic terrain coverage on normal worlds.
- Reduced Atomic crater depth to prioritize wider terrain coverage. Visual effects are unchanged.
- Atomic now levels high terrain first instead of leaving tall ridges across its crater when terrain work stops.

### Fixed

- Fixed Singularity rays remaining after death and collapse, including unloaded areas.
- Fixed skills staying unavailable after dying and respawning, including when another skill was selected during cooldown.
- Inactive cinematic effects no longer block other mods from adjusting zoom.
- Released Earth Drill and Supernova blocks no longer disappear when the caster dies.
- Fixed displaced spell blocks remaining in the air after dying and reloading their area.
- Ongoing spells no longer pull in or damage their caster after respawning.
- Supernova no longer leaves displaced blocks that can return inside its blast.

## [1.3.4]

This release includes all eight supported builds.

### Added

- First public release for Minecraft 1.21.11 on Fabric and NeoForge.
- Spatial Path now pushes away other players as well as mobs.
- Admin commands to lock each wand to one skill and unlock it again.

### Fixed

- Fixed distorted screens during impact effects in Minecraft 1.21.11.
- Fixed missing surfaces on wand models in Minecraft 1.21.11.

## [1.3.3]

### Added

- Separate cooldowns for each skill.

### Changed

- Longer cooldowns at higher charge levels. Damage is unchanged.
- Existing stock cooldowns update automatically; custom settings are preserved.

### Fixed

- Atomic now destroys blocks within its expanding light column.
- Atomic terrain destruction expands in a circle instead of square layers.

## [1.3.2]

### Added

- Config: Damage and cooldown settings for individual skills and charge levels.
- Config: A setting to disable Supernova's instant kills.
- The wand now deals 5 damage with normal attacks. All appearances share this damage.

### Improved

- Wider Atomic blast view and stronger explosion shake.
- Atomic destroys terrain across a 50% larger radius.
- Smoother, rounder Singularity charge orb with a brighter core and soft glow.
- Pixel-art skill wheel with simple backgrounds and highlighted selection areas.
- Removed loose particles while charging Singularity.
- Increased Atomic terrain clearing speed.
- Reduced repeated terrain checks and temporary allocations in Atomic rendering.
- Atomic plans terrain clearing in the background and spreads block removal across short server steps.
- Atomic's crater can reach 30 blocks deep.

### Fixed

- Fixed a Fabric 26.3 crash when drawing skill effects.
- Fixed missing spell projectiles and Atomic effects in 26.3.
- Fixed misplaced and undersized wand models in 26.3.
- Atomic stops breaking blocks before its column starts shrinking.
- Atomic now destroys campfires, banners, chests and machines inside its terrain range.
- Improved spell damage against modded bosses, including boss damage caps.
- Added hit support for Desert Behemoths sandworm segments.
- Atomic now clears lava as well as water inside its crater.
- Prevented full-turn head blending during Atomic.
- Atomic now retries rejected hits instead of permanently skipping the target.
- Earth Drill now respects zero damage settings for its final slam.

## [1.3.1]

### Fixed

- Atomic now clears water inside its crater instead of leaving it floating after the ground is destroyed.

## [1.3.0]

### Added

- New skill: **I am Atomic**, with a full cutscene and player-controlled release.
- Custom Atomic sound effects and heartbeat audio while holding.
- **Aqua Heartia** and **Shadow Blade** appearances, with automatic switching by skill.
- **K** settings menu for wand appearance and visual effects.
- More settings for damage, cooldowns and terrain destruction, including damage-only spells.

### Improved

- Atomic's camera can pass through blocks. Skipping its camera after detonation restores movement.
- Reworked the **V** skill selection menu.
- Refined wand models, holding poses and spell effects.

### Fixed

- Older settings files now gain new options without resetting your choices.
- Added missing crafting recipes in the two Minecraft 1.20.1 versions.
- Fixed Atomic camera recovery after switching away from the game.
- Fixed gaps beneath Atomic's light column and improved its distant camera view.
- Fixed several block restoration and visual issues.

### Supported versions

- **1.21.1:** Fabric and NeoForge.
- **1.20.1:** Fabric and Forge.

---

## [1.1.1] - 2026-10-24

### Fixed

- Fixed visual aura/outline appearing around terrain and trees during Skill 4 (Supernova), even when playing without shaders. Einstein Ring, violet halo, and stellar flare are now strictly occluded by foreground blocks instead of bleeding over them.
- Suppressed glowing tags and outlines across all display entities (including singularity tether beams).

---

## [1.1.0] - 2026-10-24

### Added

- NeoForge 1.21.1 support: The mod now runs on both Fabric and NeoForge.
- Skill 1 (Spatial Path): Added a smooth expanding shockwave animation when activating the skill.
- Skill 2 (Singularity): Added a rotating energy orb in front of the wand while charging, with particles swirling inward as you charge.

### Changed & Balanced

- Skill 2 (Singularity): Regular mobs under 50 HP are crushed immediately when the orb collapses. Bosses and high-health mobs (such as the Ender Dragon and Wither) now take heavy burst damage instead of dying instantly.
- Skill 4 (Supernova): Adjusted damage on bosses so they take massive damage instead of being instantly deleted, making boss fights much more fun.

### Fixed

- Fixed an issue where dying with Skill 1 active caused floating blocks to stay permanently stuck. The skill now resets cleanly on death and restores all blocks.
- Fixed bright purple outlines appearing around blocks and trees when playing with shaderpacks (such as Complementary).
- Fixed sharp lines cutting across the screen and player hand when standing close to the black hole effect.

---

## [1.0.0] - 2026-10-21

### Initial Release

- Added the God Wand with 5 unique skills:
  - Skill 1 (Spatial Path): Walk straight through mountains (the path closes behind you), form temporary bridges across gaps, and block incoming enemy projectiles.
  - Skill 2 (Singularity): Lift ground blocks and mobs into the air, with early collapse to crush enemies. Restores terrain completely.
  - Skill 3 (Earth Drill): Pull up boulders into a spinning drill and slam the ground to create a crater.
  - Skill 4 (Supernova): Long-range charged spell that opens a black hole and detonates in a massive explosion.
  - Skill 5 (Stone Cannon): Charge a rock drill in front of you and fire a high-speed piercing projectile.
- Added quick skill selection wheel (hold V by default).
- Added survival crafting recipe in the standard Crafting Table.
- Added dedicated creative tab for God Wand.
