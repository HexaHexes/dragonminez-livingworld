# Repo rules — dragonminez-livingworld

Repo-specific rules and notes. The org-wide `agents/AGENTS.md` beside this file is
maintained in [`neoforge-mod-template`](https://github.com/HexaHexes/neoforge-mod-template)
and pulled in verbatim — **never hand-edit it.** Everything in this file is this
repo's own and is edited freely; keep it aligned with the org rules rather than
restating them.

**Repo:** `HexaHexes/dragonminez-livingworld` — **Mod ID:** `dmzlivingworld` (rename to
`livingworld` tracked with the identity work) — **Branch:** `main` (Stonecutter tree;
one node today)
**Platform:** Minecraft 1.20.1 / Forge 47.4.10 on ModDevGradle LegacyForge (Gradle 9,
JDK 21 toolchain, release 17) — **Jar:** `versions/1.20.1-forge/build/libs/dmzlivingworld-forge-1.20.1-<version>.jar`

One-paragraph description: Living World absorption for the Dragon Ball pack — persistent
fighters with memories, relationships, factions and daily lives, world events and
incidents, wanted/peacekeeper systems, meditation, and the Whis god ki / Beerus destroyer
training programs re-implemented from DMZ Sparking on Living World's own surface. GPL-3.0
fork of lirou-coder/DragonMineZ-LivingWorld-RENEWED (permitted continuation from 2.2.0).

**Dependencies**
- Required: Minecraft 1.20.1, Forge, DragonMineZ (`maven.modrinth`, runtime + compile),
  GeckoLib 4.8.6, Curios, TerraBlender (MDG lists the graph explicitly - not transitive).
- Compile-only: DMZ Sparking (`curse.maven:dmzsparking-1663613:9657085`, pinned) - the
  training programs re-implement its mechanics on this mod's own surface and read its
  decompiled rules as the parity source; Sparking is also a runtime GameTest dependency.

**Test:** `./gradlew runGameTestServer` — `LivingWorldGameTests` (5 tests).
`expectedTests = 5` in the shared `build.gradle` must match the `@GameTest` count.

**Gotchas**
- The tree carries a single Stonecutter node (`1.20.1-forge`) on purpose: the mod's
  dependencies ship for Forge 1.20.1 only. Adding a target is a
  `versions/<node>/gradle.properties`, a `settings.gradle.kts` node line and (for a new
  loader) a `build.<loader>.gradle`.
- The Sparking mixins ship as `dmzlivingworld.sparking.mixins.json` (Jar manifest
  `MixinConfigs`, next to `dmzlwfusion.mixins.json`); the Mixin annotation processor
  generates `dmzlivingworld.refmap.json` (both configs declare it). DMZ-targeting
  mixins keep SRG names with `remap = false`; the gametest harness fails the build on
  any `InvalidMixinException` in the log, so a broken apply surfaces in CI.
- `PunchMachineEntity.hurt` returns before any Forge damage hook - the lesson target
  hook rides the minimal DMZ mixin; never "replace" it with an event.
- Spar/lesson/exercise exclusivity is enforced at both spar entry paths in
  `SparManager`; every new activity must join it plus the census gates (no new global
  tick handlers, no `getAllEntities`).
- The Meditation system (`com.kunyo.dbzmeditation`) is bundled, not a dependency: its
  assets/data live under their own `dbzmeditation` namespace and its config is its own.
- The god ki / destroyer records live in player persistent data (`lw_godki`,
  `lw_destroyer`) - unprefixed subkeys, never rename casually.
- Client arrays never load in CI (gametests run a dedicated server): launch `runClient`
  once before releasing screen work.
- 1.20.1's GameTest runner resolves `template = "empty"` from `run/gameteststructures`,
  which the shared harness materialises as `empty.snbt` before every run.
- Migration note (template parity): ForgeGradle 6 was replaced by ModDevGradle
  LegacyForge in the Stonecutter migration; `fg.deobf` became
  `modCompileOnly`/`modRuntimeOnly`, and the old `mixin.env.remapRefMap` dev property
  is gone because MDG remaps dependency jars onto the classpath itself.
