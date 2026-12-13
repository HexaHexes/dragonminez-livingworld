# Performance gates: population budget and tick census

Binding for every PR in this repository (integration plan: issue #1; budget and census
gate: issue #3). The pack runs **two** NPC population engines after absorption -
Sparking's city residents and this mod's open-world ambient fighters - plus DMZ's quest
NPCs and saga entities. Uncoordinated, the combined count is this mod's main
server-cost risk.

## NPC population budget (one block, both mods)

The pack-side source of truth for all NPC population settings:

| Setting | Mod | Pack value | Shipped default | Note |
|---|---|---|---|---|
| `nearbyFighterCap` | this mod | **12-16** | 20 | lowered to leave headroom for city residents |
| `nearbyHostileCap` | this mod | 6 | 6 | clamped to the fighter cap in code |
| `npcDespawnProtectionRadius` | this mod | 288 | 288 | kept so loaded NPCs do not flicker |
| `maxCompanions` | this mod | 5 | 5 | the pack's single companion cap once #7 stands Sparking's down |
| `residentsPerBuilding` | Sparking | 0.5 | 0.5 | unchanged |
| `traffic` | Sparking | **false** | false | Sparking's own comment: up to 24 driving cars cost frame rate |

Rationale: the caps bound entity-AI cost, the dominant runtime term. Companion budget
collapses to one number when this mod's system is the only live one (#7); until then
both systems' caps count against the same entity budget and the LW cap should sit at
the low end of the range.

Applying these values to the pack instance (its `config/` folder) is a pack-side step;
this table is the source of truth for what to apply.

## Tick census

Baseline measured 2026-12-13 by scanning jar constant pools for `TickEvent` references
(each `.class` decoded as Latin-1, substring match - the same method for every re-count):

| Jar | Classes with TickEvent refs | Server | Level | Player | Client | Render | generic (base/Phase only) |
|---|---|---|---|---|---|---|---|
| `dmzsparking-1.5.1.jar` | **201** | 92 | 24 | 59 | 28 | 2 | 4 |
| `dmzlivingworldrenewed-2.5.1-HOTFIX.jar` (fork HEAD `08cbb03`) | **45** | 34 | 0 | 4 | 3 | 0 | 4 |

Per-type counts sum above the unique total because a few classes reference two event
types. Sparking's generic-only four: `AllyFight`, `ClassicScaling`, `SpectatorUpkeep`,
`SceneShield`. This mod's generic-only four: `FighterScientistManager`,
`GuardVillagersCompat`, `NamekianWarriorCompat`, `HostileMobFighterTargetManager`.

### Re-count procedure

Run after every integration step (ported packages, merged systems, removed bridges),
over this mod's built jar (`build/libs/`), and compare against the table:

```powershell
$enc = [System.Text.Encoding]::GetEncoding(28591)
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead($jar)
$any = 0
foreach ($e in $zip.Entries) {
    if ($e.FullName -notmatch "\.class$") { continue }
    $s = $e.Open(); $ms = New-Object System.IO.MemoryStream; $s.CopyTo($ms); $s.Close()
    if ($enc.GetString($ms.ToArray()).Contains("TickEvent")) { $any++ }
    $ms.Dispose()
}
$any
```

Rules:

- The delta against the previous count must be explainable in the PR.
- Sparking's count stays unchanged unless one of its systems was deliberately stood
  down - the meditation (#6) and companion (#7) verdicts will lower it, and the PR that
  flips those switches records exactly which handler classes left.
- **No new global tick handler** without justification stated in the PR. Merged systems
  reuse Sparking's existing event hooks; this mod keeps Living World's shape: one
  staggered spawner plus entity-AI-proportional cost.

## `getAllEntities` rule

**No `getAllEntities` anywhere in this repository.** Entity queries are radius-bounded
AABB queries with `hasChunk` checks, and chunks are never force-loaded (Living World's
own spawner pattern is the standard). Sparking has 11 classes using it - do not copy
that pattern.

Current state at fork HEAD `08cbb03`: **18 call sites in 11 classes** - remediation
backlog, removed as each class is touched during absorption; zero before the
absorption is declared complete.

| Class | Sites |
|---|---|
| `FighterAfterlifeManager` | 5 |
| `FighterMemoryManager` | 3 |
| `WorldMenaceManager` | 2 |
| `LivingWorldCommands` (player command, not a scan) | 1 |
| `AmbientFighterSpawner` | 1 |
| `FactionRequestManager` | 1 |
| `FighterInstantTransmissionManager` | 1 |
| `FighterLegacyManager` | 1 |
| `LivingWorldDataResetManager` | 1 |
| `RedRibbonExperimentManager` | 1 |
| `WorldMenaceSummonManager` | 1 |

The World Menace and Red Ribbon rows disappear if their packages are not ported (#5:
they convert into worldbosses/raids on the expandedworlds side).

## PR checklist

Enforced by `.github/PULL_REQUEST_TEMPLATE.md`:

1. No new global tick handler without justification.
2. No `getAllEntities` added.
3. Tick-census delta explained (or: no system added/removed).
4. No code crosses the license boundary: GPL-3.0 stays in this repo; the LGPL-2.1
   addons consume it as a dependency or through data/events only.
