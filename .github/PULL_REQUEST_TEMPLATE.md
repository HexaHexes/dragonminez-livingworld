## Summary

<!-- What and why; link the issue(s) this implements. -->

## Performance gate (docs/performance.md - issues #1 and #3)

- [ ] No new global tick handler (justify below if unavoidable)
- [ ] No `getAllEntities` added (radius-bounded AABB + `hasChunk` only; never force-load)
- [ ] Tick-census delta explained (or: no system added/removed)

## License boundary (issue #1)

- [ ] No code crosses the GPL-3.0 boundary: this repo's code stays here; the LGPL-2.1
      addons consume it as a dependency or through data/events only

## Gates

- [ ] `gradlew build` green (compile + jar + reobf)

## Notes

<!-- Justifications for any unchecked gate, design decisions, testing done. -->
