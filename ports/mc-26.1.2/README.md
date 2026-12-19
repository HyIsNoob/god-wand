# God Wand — Minecraft 26.1.2

Fabric and NeoForge builds include all 13 skills, models, custom SFX, interactive Atomic release and current balance/config settings. Gameplay, shaderpack compatibility and multiplayer still need in-game validation.

Run from this directory with **Java 25**:

```powershell
.\gradlew.bat build                # both loaders and shared tests
.\gradlew.bat :fabric:build        # Fabric only
.\gradlew.bat :neoforge:build      # NeoForge only
```

Outputs use the mod_version from the root gradle.properties file.

- `fabric/build/libs/godwand-fabric-26.1.2-<version>.jar`: Fabric Loader 0.18.4+ and Fabric API for 26.1.2.
- `neoforge/build/libs/godwand-neoforge-26.1.2-<version>.jar`: NeoForge 26.1.2.125+ for Minecraft 26.1.2.

Install exactly the JAR matching your loader, on both client and server. Local test copies are collected in the canonical `build/release/26.1.2/`. JARs are not published to GitHub.

The build does not launch Minecraft. See [development](../../docs/DEVELOPMENT.md) for build commands and verification limits. [LICENSE](../../LICENSE) separates MIT Java code, reserved custom assets/SFX, and the OFL font.

Routine changes belong in canonical common source; this directory retains native-only bridges and loader hooks. Root releaseJars builds this port with the other eight variants. See [shared sources](../../docs/SHARED_SOURCES.md).
