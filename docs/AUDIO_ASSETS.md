# God Wand audio assets

Current mixes were supplied by the owner as CC0-only replacements. This records the owner's designation, not an independent rights audit. Encoded from MP3 to OGG Vorbis without trimming, normalization or timing edits.

- `sounds/atomic_charge.ogg` — source `Atomic-first-CC0-only.mp3`, 22.440 seconds; SHA-256 `4dd748519799aa4569436ec103234a329a0dd9c491aea91960c1105223856c13`.
- `sounds/atomic_blast.ogg` — source `Atomic-second-CC0-only.mp3`, 23.304 seconds; SHA-256 `33f1eb05248875cf23ad35ae6ca75fa2d7d5c82a65e461cb37c08733fbffc9fc`.
- `sounds/earth_drill_sequence.ogg` — source `Earth-Drill-CC0-only.mp3`, 13.344 seconds; SHA-256 `c32a1f3464af107c52d643871a97fb036037667cece4f89f19df1c95b676d822`.
- `sounds/supernova_sequence.ogg` — source `Supernova-CC0-Only.mp3`, 36.672 seconds; SHA-256 `e89ef6b5f5c064637b4083fff142487ed581f2b7060bc7611d71323a3cab670f`.

Atomic charge starts on cast; blast starts on the RELEASE packet at the release flash, before the explosion. Charge continues through hold, and audio tails finish normally; cancellation and world reset stop playback. The heartbeat uses vanilla Minecraft audio.

Previous audio is retained in a local backup outside the repository and is not included in new JARs.

## Ki kit (1.12.0)

`sounds/ki/*.ogg` (25 files) are layered from CC0 recordings on Freesound, with no Minecraft audio. Each number is a page at `https://freesound.org/s/<number>/`:
59995, 60002, 60005, 60007, 60026, 114253, 157245, 197266, 242721, 244926, 260555, 332003, 333695, 366091, 403252, 422623, 437881, 449992, 449996, 490266, 512471, 536741, 542561, 664407, 693655, 718183, 719831, 721250, 727965, 729536, 735350, 741175, 760509, 774245, 787668, 812392, 826216, 826672, 845165, 846943, 849412, 849806, 855303, 856174, 859482, 860781, 864689, 867248.

`KiSound` plays them. They are stereo, so it works out the distance to the caster itself. Loops last as long as `KiClient` asks for them each tick.
