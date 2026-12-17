# Repo rules — dragonminez-livingworld

Repo-specific rules and notes. The org-wide `agents/AGENTS.md` beside this file is
maintained in [`neoforge-mod-template`](https://github.com/HexaHexes/neoforge-mod-template)
and pulled in verbatim — **never hand-edit it.** Everything in this file is this
repo's own and is edited freely; keep it aligned with the org rules rather than
restating them.

**Repo:** `HexaHexes/dragonminez-livingworld` — **Mod ID:** `dmzlivingworld` (rename to
`livingworld` tracked with the identity work) — **Branch:** `main` (single-target line —
this repo is NOT a Stonecutter tree; see Divergences)
**Platform:** Minecraft 1.20.1 / Forge 47.4.10 / ForgeGradle 6 on Gradle 8.8 / JDK 21
runtime, bytecode 17 — **Jar:** `build/libs/dmzlivingworld-<version>.jar`

One-paragraph description: Living World absorption for the Dragon Ball pack — persistent
fighters with memories, relationships, factions and daily lives, world events and
incidents, wanted/peacekeeper systems, meditation, and the Whis god ki / Beerus destroyer
training programs re-implemented from DMZ Sparking on Living World's own surface. GPL-3.0
fork of lirou-coder/DragonMineZ-LivingWorld-RENEWED (permitted continuation from 2.2.0).

**Dependencies**
- Required: Minecraft 1.20.1, Forge, DragonMineZ (`maven.modrinth:dragonminez`, runtime +
  compile), GeckoLib 4.8.4 (`curse.maven`).
- Compile-only: DMZ Sparking (`curse.maven:dmzsparking-1663613:<fileId>`), pinned — the
  training programs re-implement its mechanics on this mod's own surface and read its
  decompiled rules as the parity source; Sparking is also a runtime GameTest dependency.

**Test:** `./gradlew runGameTestServer` — `LivingWorldGameTests` (5 tests).
`expectedTests = 5` in `build.gradle` must match the `@GameTest` count.

**Gotchas**
- The Sparking mixins ship as `dmzlivingworld.sparking.mixins.json` (Jar manifest
  `MixinConfigs`, next to `dmzlwfusion.mixins.json`) and need SRG refmaps: the build
  runs `mixin.env.remapRefMap` with `build/createSrgToMcp/output.srg`. DMZ-targeting
  mixins use class-level `remap = false`; MC-method targets keep SRG names with
  annotation-level `remap = false` (proven by `SanctionedMatchDamageMixin`).
- `PunchMachineEntity.hurt` returns before any Forge damage hook — the lesson target
  hook rides the minimal DMZ mixin; never "replace" it with an event.
- Spar/lesson/exercise exclusivity is enforced at both spar entry paths in
  `SparManager`; every new activity must join it plus the census gates (no new global
  tick handlers, no `getAllEntities`).
- The Meditation system (`com.kunyo.dbzmeditation`) is bundled, not a dependency: its
  assets/data live under their own `dbzmeditation` namespace and its config is its own.
- The god ki / destroyer records live in player persistent data (`lw_godki`,
  `lw_destroyer`) — unprefixed subkeys, never rename casually.
- Client arrays never load in CI (gametests run a dedicated server): launch `runClient`
  once before releasing screen work.

**Divergences from the template (deliberate, this repo predates Stonecutter)**
- Single-target ForgeGradle build on the `main` branch; `ci.yml` and the release
  workflow are this repo's own (the template's assume a Stonecutter multi-node tree:
  per-node test-result aggregation, versions/<node>/ jar paths, lockstep bare-version
  tags). The release tag keeps the `forge-1.20.1-<version>` scheme until the pack's
  tooling is re-pointed.
- `config/spotbugs-exclude.xml` carries this repo's line-pinned grandfathered
  suppressions (the #11 burn-down) beside the shared decisions — it is a superset of
  the template's file and must not be replaced verbatim.
- `.github/PULL_REQUEST_TEMPLATE.md` carries this repo's own performance gate
  (#3 census) and license boundary (#1) checklists beside the template sections.
