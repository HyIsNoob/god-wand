# One source, ten builds

## Normal development

Edit gameplay, skill timings, damage/configuration, models, menus, effects and assets in `common/src/main/`. Add a new common Java class or asset there: all ten builds receive it automatically. The canonical release version is only `gradle.properties` at the repository root.

Run from the root:

```powershell
.\gradlew.bat releaseJars
```

This generates version adapters, runs tests and builds Fabric/NeoForge 1.21.1, Fabric/Forge 1.20.1 and Fabric/NeoForge 26.3. Install JDK 17, 21 and 25. The checked-in daemon criteria select Java 25 to run Gradle, even when the wrapper starts from Java 17 or 21. Compiled game targets remain Java 17 for 1.20.1, Java 21 for 1.21.1 and Java 25 for 26.3. Add `--offline` when dependencies are cached. No Minecraft instance is launched. No JAR is published to GitHub.

The source of truth is not a generated copy. `build/shared/<profile>/src/main/` is disposable build output. Do not commit or maintain that output. The old duplicated common files have been removed from each port's `src/main/`.

## What stays version-specific

| Location | Responsibility |
| --- | --- |
| `common/src/main/` | Gameplay and ordinary skill/UI/VFX edits, once for every target |
| `compat/profiles/fabric-1.20.1/` | Java 17/1.20.1 API and Fabric-specific adapter hunks |
| `compat/profiles/forge-1.20.1/` | Java 17/1.20.1 API and Forge-specific adapter hunks |
| `compat/profiles/mc-1.21.11/` | Java 21 rendering, persistence and loader API adapters for Minecraft 1.21.11 |
| `compat/profiles/mc-26.3/` | Java 25 native rendering, item/screen/input, registry and damage API hunks |
| `fabric/`, `neoforge/`, `fabric-1.20.1/src/main/`, `forge-1.20.1/src/main/` | Loader registration/network entry points and metadata |
| `ports/mc-1.21.11/common/src/main/` | Native 1.21.11 GPU, render-state, post-effect and mixin API bridges |
| `ports/mc-26.3/common/src/main/` | Native-only bridges and mixins that have no canonical 1.21.1 counterpart |
| `ports/mc-1.21.11/fabric/`, `ports/mc-1.21.11/neoforge/`, `ports/mc-26.3/fabric/`, `ports/mc-26.3/neoforge/` | Native loader lifecycle, render events, networking, access rules and metadata |
| Per-version `src/test/` | Tests against that Minecraft API; root common tests remain the primary behavior suite |

Adapters are explicit JSON before/after hunks. Builds reject a missing/ambiguous anchor, shared Java exclusions, or a local file shadowing canonical source. They never silently fall back to old port code. An error gives the profile and file that needs attention. Common behavior changes should not be recorded as adapter differences.

Most routine changes need only the canonical file. A new Minecraft API call or render lifecycle change can require a small adapter edit. Adding a skill still requires registering any genuinely new payload/entity/render type in each loader's existing registration hook; do not implement the skill algorithm separately per version. A single download across Minecraft versions is a separate packaging choice and is not required for this shared-source build.

Minecraft 26.3 rendering has two native contracts: Fabric procedural GPU uploads/fences run at `LevelRenderEvents.END_MAIN`, after vanilla closes its main render pass; NeoForge uses `AfterLevel`. Native item layers still apply vanilla's `-0.5` origin shift, so the canonical renderer's `+0.5` compensation must remain. The native model-origin regression test exercises the complete extracted vertex path for both hands and the inventory view.

## Updating an API adapter

The 26.3 GPU bridge uses RenderPearl's indexed draw order: index count, instance count, first index, vertex offset, first instance. Its command-submission test checks a real extracted quad through `flush`; geometry-only tests cannot detect an empty GPU draw.

When a conflict is real, inspect the named `compat/profiles/<profile>/<java-or-resources>/<path>.json`. Update its small `before`/`after` hunks for the current canonical code. Preserve the shared algorithm and limit the difference to the API boundary.

For a larger adapter edit, create an updated desired file at its generated path, then explicitly capture that one file (Python 3 is optional maintainer tooling, not needed for normal builds):

```powershell
python tools/capture-compat.py mc-26.3 java/net/godwand/skill/AtomicCrater.java
.\gradlew.bat releaseJars
```

Inspect the JSON diff before accepting it. Do not regenerate every adapter to hide a gameplay conflict. `manifest.json` documents native resource exclusions and the legacy `recipe`/`advancement` directory renames.

## Verification limits

A successful aggregate build proves generation, Java/API compilation, automated tests and packaging for ten targets. It does not prove visual equality under shaderpacks, FPS, all boss-mod internals or multiplayer behavior. Fabric and NeoForge 1.21.11 and 26.1.2 are included.

## Sky effects and scene capture

- Register every sky replacement in `SkyCloudPolicy.hidden()`. Use the local viewer, current level and the actual visible interval, including charge, cancellation and fade. Keep normal clouds for effects that only draw in front of the sky. Never save or change the user’s cloud option. Several casts may overlap. Enuma Elish shows its storm to witnesses up to 150 blocks away, so `EaView.coversSky()` applies to them too.
- The effective cloud getter covers vanilla and replacement renderers. Keep the early render pass guard on 1.20.1 and 1.21.1, and the Distant Horizons hook on Forge. A post effect that reads sky depth can still show cloud-shaped holes even after reordering draw calls.
- Test looking up from below the cloud layer with Fast, Fancy and Off, including Embeddium or Sodium. Check an overlapping cast, cancellation, expiry and a world change. Clouds must return only after the last sky replacement ends. Verify the saved video option stays unchanged.
- On 1.21.11 sample the current color and depth views into a separate target. Preserve RGB even when scene alpha is zero. Check Cleave, Rend and both domains while rotating the camera, with and without Iris. Compare the frame before, during and after a cast.
