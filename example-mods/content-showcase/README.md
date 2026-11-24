# Content Showcase: The Glassworks

The same playable add-on in [Lua](lua/main.lua) and [API-only Java](java/src/main/java/dev/spdmaker/example/showcase/ContentShowcase.java). Each version includes its own metadata, translations and original pixel art. Neither requires any other example mod. Use **one version per fresh test instance**: the versions have different mod IDs, so swapping them in an existing save does not migrate content.

## Desktop

Use JDK 17 or 21 and an unmodified SPD 4.0.2 desktop JAR at `build/vanilla/spd-4.0.2.jar`. If the game JAR is elsewhere, add `-PspdGameJar=/path/to/spd-4.0.2.jar` to the launch command. From the repository root, install **one**:

```sh
# Lua: copy the directory, with spd.mod.json directly inside it.
mkdir -p build/instances/showcase-lua/mods
cp -R example-mods/content-showcase/lua build/instances/showcase-lua/mods/content-showcase-lua
./gradlew :loader-pc:run -PspdGameDir=build/instances/showcase-lua
```

```sh
# Java: build and install the API-only JAR, not the API dependency itself.
./gradlew :example-mods:content-showcase:java:jar
mkdir -p build/instances/showcase-java/mods
cp example-mods/content-showcase/java/build/libs/content-showcase-java.jar build/instances/showcase-java/mods/
./gradlew :loader-pc:run -PspdGameDir=build/instances/showcase-java
```

## Android

Use the SPD Maker Android kernel and select a test instance from **Mods → Instances**. If building the kernel or packaging Java, set `ANDROID_HOME` to the SDK with Platform 36 and Build Tools 36.0.0. `./gradlew :loader-android-aot:assembleKernel` produces `build/phase2/spd-kernel-debug.apk`.

Build one import package from the repository root:

```sh
# Lua: keep the manifest, entry script and resources at the root of the ZIP.
mkdir -p build
output="$PWD/build/content-showcase-lua.zip"
(cd example-mods/content-showcase/lua && zip -r "$output" spd.mod.json main.lua en.properties textures)
```

```sh
# Java: use the D8-packed JAR on Android, not the desktop JAR.
./gradlew :example-mods:content-showcase:java:jar :spd-api:jar
mkdir -p build
python3 tools/package_api_mod.py \
  example-mods/content-showcase/java/build/libs/content-showcase-java.jar \
  build/content-showcase-java-dex.jar
```

From the game's title screen, use **Mods → Import** to import the ZIP or DEX JAR and accept the restart. Only install Java mods you trust.

## Play through the showcase

1. Start a new solo run as the **Glasswright**. This Warrior-based class starts with a **Dew Tonic** and a **Ward Scroll**. Drink the tonic after taking damage to restore up to 8 HP; read the scroll to gain 6 shielding.
2. On dungeon depth 1, use the **extra down stair near the starting up stair** (not the normal exit to depth 2). It leads to the **Glassworks**, a one-floor side branch. The stair you arrive on returns you to depth 1.
3. Speak to **Keeper Tansy** near the stairs. Pick up the **Ward Lantern** just north of her, equip it, and let it accumulate charge by taking a few turns. Use **Kindle** once it has at least one charge to gain 4 shielding.
4. Go east to the chest, past the rat, and open it and pick up the **Brass Lens**. Bring it back to Tansy for **25 gold** and **2 alchemy energy**. Speak to her again for a shop selling tonics, scrolls and Sungrass seeds. The lens is consumed and the quest cannot pay out twice, including after saving and reloading.
5. Pick up the tonics and Sungrass seeds on either side of the **alchemy pot** south of Tansy. Tap the pot and combine **1 Dew Tonic + 1 Sungrass seed + 2 energy → 1 Ward Scroll**. Any hero can visit the branch and use its services.
6. As the Glasswright gains levels, put a point into **Pocket Ward** and use it from the action indicator. Tier 2 unlocks **Paper Armour** (shielding on reading). Choose **Lamplighter** with Tengu's mask to unlock the tier-3 **Second Wind** (healing on kills), and **Beacon** with the Dwarf King's crown to unlock the tier-4 **Bright Flame** (shielding on artifact use).

**Challenge:** On a profile where vanilla challenges are unlocked (after a victory), open the hero selection run options, choose **Challenges**, and enable **Thin Draughts** before starting a new run. Dew Tonic now restores at most **3 HP** and logs a different message. With at least 8 HP missing, compare it against an unchallenged run. The challenge does not change other healing or the recipe.
