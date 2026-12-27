# God Wand audio assets

Current mixes were supplied by the owner as CC0-only replacements. This records the owner's designation, not an independent rights audit. Encoded from MP3 to OGG Vorbis without trimming, normalization or timing edits.

- `sounds/atomic_charge.ogg` — source `Atomic-first-CC0-only.mp3`, 22.440 seconds; SHA-256 `4dd748519799aa4569436ec103234a329a0dd9c491aea91960c1105223856c13`.
- `sounds/atomic_blast.ogg` — source `Atomic-second-CC0-only.mp3`, 23.304 seconds; SHA-256 `33f1eb05248875cf23ad35ae6ca75fa2d7d5c82a65e461cb37c08733fbffc9fc`.
- `sounds/earth_drill_sequence.ogg` — source `Earth-Drill-CC0-only.mp3`, 13.344 seconds; SHA-256 `c32a1f3464af107c52d643871a97fb036037667cece4f89f19df1c95b676d822`.
- `sounds/supernova_sequence.ogg` — source `Supernova-CC0-Only.mp3`, 36.672 seconds; SHA-256 `e89ef6b5f5c064637b4083fff142487ed581f2b7060bc7611d71323a3cab670f`.

Atomic charge starts on cast; blast starts on the RELEASE packet at the release flash, before the explosion. Charge continues through hold, and audio tails finish normally; cancellation and world reset stop playback. The heartbeat uses vanilla Minecraft audio.

Previous audio is retained in a local backup outside the repository and is not included in new JARs.

## Ki kit (1.12.0)

`sounds/ki/*.ogg` (26 files) are layered from CC0 recordings on Freesound, with no Minecraft audio. Each number is a page at `https://freesound.org/s/<number>/`:
59995, 60002, 60005, 60007, 60026, 157245, 262243, 332003, 333515, 334003, 341609, 366091, 437881, 446625, 449996, 467026, 475893, 482993, 490266, 664407, 719831, 735350, 741174, 741175, 754772, 760509, 774245, 787668, 812392, 826216, 846943, 849412, 867248.

`awaken`, `bomb_gather` and `bomb_throw` were then edited by hand by the mod's owner, and `bomb_hold` is made from that `bomb_gather`.

`KiSound` plays them. They are stereo, so it works out the distance to the caster itself. Loops last as long as `KiClient` asks for them each tick.

## Enuma Elish (1.11.0)

The five mono 48 kHz Vorbis mixes under `sounds/enuma/` use CC0 recordings from Freesound. The draw leads into a looping hold. Firing starts the storm and then the collapse, which rings on after the cast ends. Cancelling plays a separate tail.

| Source | Recording | Mixes |
|---|---|---|
| [174493](https://freesound.org/s/174493/) | `174493__unfa__firework-candle.flac` | collapse,draw |
| [186932](https://freesound.org/s/186932/) | `186932__readeonly__fire_explosion.wav` | collapse,storm |
| [197266](https://freesound.org/s/197266/) | `197266__qubodup__wind-water-aura.flac` | draw,hold |
| [242721](https://freesound.org/s/242721/) | `242721__sergeeo__burning-air.wav` | draw,storm |
| [333515](https://freesound.org/s/333515/) | `333515__oscaraudiogeek__flash-and-quicksilver.wav` | draw,storm |
| [366091](https://freesound.org/s/366091/) | `366091__bevibeldesign__huge-explosion-part-1-shockwave.aiff` | storm |
| [490266](https://freesound.org/s/490266/) | `490266__anomaex__sci-fi_explosion_2.wav` | storm |
| [591873](https://freesound.org/s/591873/) | `591873__funwithsound__train-horn-71-distant-clean.mp3` | storm |
| [693655](https://freesound.org/s/693655/) | `693655__kanakanna__implosion.wav` | cancel,storm |
| [735350](https://freesound.org/s/735350/) | `735350__vrymaa__wind-hurricane-typhoon-storm.wav` | cancel,collapse,draw,hold,storm |
| [741175](https://freesound.org/s/741175/) | `741175__qubodup__massive-explosion.flac` | collapse,storm |
| [746550](https://freesound.org/s/746550/) | `746550__audiopapkin__trailer-sfx-element-ps013.wav` | draw,storm |
| [755974](https://freesound.org/s/755974/) | `755974__audiopapkin__sound-design-elements-sfx-ps-0024.wav` | draw |
| [760509](https://freesound.org/s/760509/) | `760509__samsterbirdies__astronomical-explosion.flac` | collapse,storm |
| [774245](https://freesound.org/s/774245/) | `774245__thelittlecrow__rocket-launch-boost-and-burning-version-a.wav` | storm |
| [812392](https://freesound.org/s/812392/) | `812392__zeraora__forcefield-hum-2.wav` | draw,hold,storm |
| [812756](https://freesound.org/s/812756/) | `812756__audiopapkin__sound-design-elements-sfx-ps-047.wav` | draw |
| [812768](https://freesound.org/s/812768/) | `812768__audiopapkin__sound-design-elements-sfx-ps-072.wav` | draw,hold,storm |
| [826216](https://freesound.org/s/826216/) | `826216__rohhsadotcom__powerful-rumbly-hellish-impact.wav` | cancel,collapse,storm |
| [845165](https://freesound.org/s/845165/) | `845165__danjfilms__cinematic-boom-deep-synth-hit-stab.wav` | draw,storm |
| [849412](https://freesound.org/s/849412/) | `849412__cvltiv8r__magical-impact-with-trippy-trail-fx.wav` | draw |
| [864689](https://freesound.org/s/864689/) | `864689__bassimat__abyssal-warped-wavetable-drone-by-mantice.wav` | draw,hold |
| [867248](https://freesound.org/s/867248/) | `867248__bassimat__astronomical-energy-zap-with-futuristic-laser-burst.wav` | draw,hold,storm |
| [873404](https://freesound.org/s/873404/) | `873404__cat-fox_alex__riser_hardstyle-horn_f.wav` | storm |
