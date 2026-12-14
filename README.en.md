# JEI-REI Bridge

[简体中文](README.md)

A NeoForge 1.21.1 mod that converts recipes registered through JEI into REI displays. Recipe categories, recipes, catalysts, and ingredients registered by any mod in the modpack are converted at runtime into REI categories and displays, and browsed through REI.

## What it is

This mod targets Minecraft 1.21.1 / NeoForge 21.1.248 / REI 16.x and provides a generic bridge with no per-mod special cases:

- JEI side (`@JeiPlugin`): calls `IJeiFeatures#disableJeiGui()` in `configureJei()`, keeping JEI's API, ingredient/recipe registration, and runtime but disabling JEI's own GUI. After `onRuntimeAvailable`, it dynamically walks all visible categories, recipes, slot ingredients, and catalysts through the public `IRecipeManager` lookup APIs (`createRecipeCategoryLookup`, `createRecipeLookup`, `createRecipeCatalystLookup`, `createRecipeLayoutDrawable`, etc.).
- REI side (`@REIPluginClient`): registers the collected data as `DisplayCategory` / `Display`. Category IDs use the JEI `RecipeType` UID; title, icon, width/height, border, and catalysts come from the JEI category and catalyst lookup; ingredients are grouped per JEI slot and mapped to `getInputEntries` / `getOutputEntries` / `getRequiredEntries`; displays render through the original JEI `IRecipeLayoutDrawable#drawRecipe`, preserving mod-specific backgrounds, slots, animations, and text; tooltips are converted to REI tooltips through `ITooltipBuilder`; clicking a slot or pressing R/U calls REI's `ViewSearchBuilder` to open the recipe/usage view.
- Load order: REI reloads its plugins on its own thread when the recipe sync packet arrives (`registerRecipesInAnotherThread=true` in this setup), while JEI starts later in the same event at LOWEST priority and calls `onRuntimeAvailable`. The mod uses a client-tick state machine to wait for the running REI reload to finish, then triggers one REI END-stage reload; if REI's automatic reload already registered the current JEI runtime, it skips the extra reload.
- Bridge-only mode: when `bridgeOnly=true` (default), two mixins intercept `CategoryRegistryImpl#acceptPlugin` and `DisplayRegistryImpl#acceptPlugin`, so REI's own plugins and other mods' REI plugins no longer register categories/displays and REI shows only the bridged content (REI's UI, item list, favorites, etc. remain). With `bridgeOnly=false`, native REI categories/displays are kept and the bridge only adds categories not already registered by REI.

### Verification

Tested on a full copy of the modpack (118 mods, including simulated, Create, AnvilCraft, etc.) with a headless Xvfb client: 131 JEI categories and 32637 recipes were converted with `failedCategories=0`, `lookupErrors=0`, `layoutErrors=0`, `badRecipes=0`, `unconvertedTypes={}`. Joining a world, opening REI, searching, R/U recipe/usage lookup, and standard slot hover/click all worked without crashes. The dedicated server starts cleanly both without and with JEI/REI present, logs only the initialization line, and loads no client classes.

### Version constraint

JEI is pinned to **19.43.0.398**. The bundled `simulated 1.3.0` inside `create-aeronautics-bundled` contains the mixin `simulated.mixins.json:silence_jei.ItemStackListFactoryMixin`, which wraps the `LOGGER.error(String,Object,Object)` call inside JEI's internal `ItemStackListFactory#create` method. Starting with JEI 19.44 that call moved into `lambda$create$2`, so on JEI 19.76.x the mixin fails injection and crashes the game during JEI startup. 19.43.0.398 is the version that still matches this mixin and already provides `IJeiFeatures#disableJeiGui()` (19.42+); JEI 19.43 does not need `mezz_config`.

## How to use

### Install

Put these two files into the client `mods/` directory:

- `jei-rei-bridge-0.1.0.jar`
- `jei-1.21.1-neoforge-19.43.0.398.jar`

Do not install any other JEI version, and do not install `mezz_config` / `mezz_config_gui` (not needed by JEI 19.43). Keep REI 16.0.799 as is.

Server: no installation is needed. If placed in a server `mods/` directory, the mod stays inert, loads no client classes, and requires neither JEI nor REI.

### Configuration

`config/jei-rei-bridge.json` defaults to:

```json
{
  "enabled": true,
  "bridgeOnly": true
}
```

- `enabled=false`: disables the bridge completely; JEI's GUI is not disabled either and REI behaves as before.
- `bridgeOnly=false` (experimental): keeps native REI categories/displays and only adds categories not already present in REI.

### Build

Java 21 and the bundled Gradle wrapper are required. Compile-time dependencies are not committed; prepare:

- `libs/`: NeoForge 1.21.1 jars for JEI 19.43.0.398, REI 16.0.799, Architectury 13.0.11, and Cloth Config 15.0.140.
- `libs-dev/`: the merged Minecraft 1.21.1 + NeoForge 21.1.248 compile artifact plus FML loader, event bus, Sponge Mixin, log4j-api, gson, commons-lang3, brigadier, datafixerupper, and JetBrains annotations.

Then run:

```bash
./gradlew build --offline
```

Output: `build/libs/jei-rei-bridge-0.1.0.jar`.

## Layout

```
jei-rei-bridge/
├── README.md                    Chinese documentation
├── README.en.md                 English documentation
├── LICENSE                      full GPL-3.0 text
├── .gitignore
├── build.gradle                 offline build script (java plugin + local jars)
├── settings.gradle
├── gradle.properties
├── gradlew / gradlew.bat / gradle/wrapper/
├── src/
│   ├── main/java/me/shinano/jeireibridge/
│   │   ├── JeiReiBridge.java            mod entry point; server reads config only
│   │   ├── BridgeConfig.java            JSON config and REI plugin suppression check
│   │   ├── client/
│   │   │   ├── ClientBootstrap.java       client tick registration
│   │   │   ├── JeiBridgePlugin.java       JEI plugin: disable JEI GUI, pass runtime
│   │   │   ├── BridgeReiPlugin.java       REI plugin: register bridge categories/displays
│   │   │   ├── BridgeScheduler.java       reload timing state machine and snapshot cache
│   │   │   ├── BridgeSnapshot.java        builds JEI category/recipe/catalyst snapshot
│   │   │   ├── BridgedCategory.java       REI category (title/icon/size)
│   │   │   ├── BridgedDisplay.java        REI display (ingredients, lazy layout)
│   │   │   ├── JeiLayoutWidget.java       draws JEI layout, forwards tooltips/clicks
│   │   │   ├── IngredientConverter.java   JEI item/fluid to REI EntryStack conversion
│   │   │   └── SimpleTooltipBuilder.java  ITooltipBuilder implementation for JEI 19.43
│   │   └── mixin/
│   │       ├── CategoryRegistryImplMixin.java  blocks other REI plugins' categories
│   │       └── DisplayRegistryImplMixin.java   blocks other REI plugins' displays
│   └── main/resources/
│       ├── META-INF/neoforge.mods.toml
│       └── jeireibridge.mixins.json
└── docs/
    └── crash-review-2026-12-14.md   JEI version compatibility crash log review
```

## Requirements

Runtime (client only): Minecraft 1.21.1, NeoForge 21.1.248, REI 16.0.799, JEI 19.43.0.398, plus REI's dependencies Architectury 13.0.11 and Cloth Config 15.0.140. The server has no extra requirements beyond those of the modpack.

Build: Java 21 and Gradle 9.2.1 (wrapper included). Third-party jars and Minecraft/NeoForge compile artifacts are not distributed with this repository; see "Build" above.

## Scope

### Known limitations

- Only item and fluid JEI ingredient types are indexed. Other custom ingredient types still render through the JEI layout but cannot be looked up from REI's item list.
- Hover tooltips, click-to-lookup, and R/U inside bridged displays are forwarded by this mod. REI-native features that depend on REI slots and transfer handlers, such as the "+" crafting transfer button and display favorites, do not apply to bridged displays.
- A few JEI categories draw items via custom `draw` code without creating visible slots (for example the block previews in AnvilCraft's mineral fountain category). These elements render correctly but cannot show tooltips or handle clicks.
- Hidden recipes/categories follow JEI's visible set at runtime. If a mod calls `hideRecipes` / `unhideRecipes` dynamically without restarting JEI, re-entering the world is needed for the bridge to update.
- Compatible only with JEI 19.42–19.43.x; do not use with JEI 19.44+ (see "Version constraint").

### Maintenance status

Verified only in this modpack environment (Minecraft 1.21.1 / NeoForge 21.1.248 / REI 16.0.799 / JEI 19.43.0.398); other versions are not guaranteed.

## License

Released under the GNU General Public License v3.0 (GPL-3.0-only); full text in [LICENSE](LICENSE). You may use, modify, and redistribute it; derivative works must also be released under GPL-3.0 with copyright and license notices preserved.
