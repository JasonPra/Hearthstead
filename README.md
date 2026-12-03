# Hollowhold

A NeoForge mod for Minecraft Java Edition 1.21.1 where players build dungeon worlds, defend their territory in the Chaos Seed, and raid each other’s creations for loot.

## Development

Use JDK 21. Open the repository root in IntelliJ IDEA as a Gradle project. Select the Gradle wrapper and set the Gradle JVM to JDK 21.

- Build the mod with `./gradlew build`.
- Launch the development client with the `runClient` Gradle task.
- Launch the development server with the `runServer` Gradle task.

On Windows, use `gradlew.bat` for terminal commands. The build writes the mod JAR to `build/libs/`.

## Mod dependencies

Hollowhold requires Terralith and Biomes O’ Plenty on both client and server.
Install Lithostitched for Terralith, and TerraBlender and GlitchCore for
Biomes O’ Plenty. Gradle supplies all five automatically for development runs.

Better Combat and Epic Fight are optional. Install either separately in a
development run’s mods folder when testing it.
