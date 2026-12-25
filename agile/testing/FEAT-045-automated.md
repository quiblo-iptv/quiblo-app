# FEAT-045 Automated Tests

`npm run check` in `web/`: the types, 707 tests in 34 files, and the build. **PASSED** on 2026-12-25.

- `test/core`: the Kotlin app's own cases, on the port of each rule, and a catalogue of 100 000 titles in time
- `test/platform`, `test/player`: every key, every fault, and both engines against fakes of the documented interfaces
- `test/ui`: whole pages, driven with the keys of a remote
- `test/boundaries.test.ts`: no layer reaches across
- `test/ui/licences.test.ts`: nothing is shipped that is not named
