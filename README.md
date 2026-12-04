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

New debug worlds start in Creative. Fly south from the cages to the design area.
The first row is centered at Z=41 and rows continue south every 42 blocks.
The building columns are at X=7, 49, 91, 133, and 175 for plains, desert,
savanna, snowy, and taiga. In new galleries, matching building types align
across columns inside a yellow concrete outline. Multiple variants of one
type use extra rows within that outline. Light gray, blue, and white mark
the individual 5-, 17-, and 34-block squares. Existing galleries keep their
original coordinates and completed plots so player edits are preserved.

Column signs identify each village set. Each plot sign lists its column, row,
and building type. The signs immediately north of each village column list the
exact biome IDs eligible for that set in regular world generation, grouped by
the biome's source. Read wrapped ID lines together. The flat regression preset
places the preview buildings independently of those biome rules.

The **Town Hall Starter Plots** are at the south end of the gallery. Each
column has an editable copy of that village style's first library template.

Use `/villagertraits` near the cages in **Hearthstead Regression Debug** to
toggle floating labels. They show each villager's appearance and inherited
traits. The two children in a newly created debug world share the two adults
as parents. Grandparent IDs appear when the family tree has those records.

Run the genetics, Epic Fight, ragdoll, and workstation regression tests with
`./gradlew runGameTestServer`.

Removal marker `HEARTHSTEAD_REGRESSION_DEBUG` links to this list. Remove the
Java `debug/` package, `data/hearthstead/structure/debug_genetics.nbt`,
`data/hearthstead_debug/`,
`assets/hearthstead_debug/`, and the `hearthstead_debug:regression` entry in
`data/minecraft/tags/worldgen/world_preset/normal.json`. The debug class
subscribes to world creation directly. Existing debug saves depend on the
temporary biome, so use a disposable save.
