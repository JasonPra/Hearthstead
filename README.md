# Hearthstead

A village overhaul in development for Minecraft Java Edition 1.21.1 and NeoForge.

## Development

Use JDK 21. Open the repository root in IntelliJ IDEA as a Gradle project. Select the Gradle wrapper and set the Gradle JVM to JDK 21.

- Build the mod with `./gradlew build`.
- Launch the development client with the `runClient` Gradle task.
- Launch the development server with the `runServer` Gradle task.

On Windows, use `gradlew.bat` for terminal commands. The build writes the mod JAR to `build/libs/`.

## Mod dependencies

Hearthstead requires Terralith and Biomes O’ Plenty on both client and server.
Install Lithostitched for Terralith, and TerraBlender and GlitchCore for
Biomes O’ Plenty. Gradle supplies all five automatically for development runs.

Hearthstead also requires Epic Fight 21.17.3.1 or newer for NeoForge 1.21.1
on both client and server. Gradle supplies it for development runs.

## Regression debug world

Choose **Hearthstead Regression Debug** under **World Type** when creating a
world. Spawn faces four villager cages, with the boy at X=1, adult male at X=5,
adult female at X=9, and girl at X=13.
The fixture uses a bedrock floor and barrier enclosures. Each cage holds one villager with two blocks of
headroom. In Creative mode, hold a barrier to see the enclosure blocks.

Removal marker `HOLLOWHOLD_REGRESSION_DEBUG` links to this list. Remove the
`debug/RegressionDebugWorld.java` class, `data/hollowhold_debug/`,
`assets/hollowhold_debug/`, and the `hollowhold_debug:regression` entry in
`data/minecraft/tags/worldgen/world_preset/normal.json`. The debug class
subscribes to world creation directly. Existing debug saves depend on the
temporary biome, so use a disposable save.
