# FEAT-050 Implementation Plan

## Approach

**Looking.** The rules are read from the registry, which every user may read. `netsh` and PowerShell would answer in
the language of the computer, or after two seconds. What decides is `lets_phones_in` in the bridge, without Windows in
it, so its tests run on every system. A firewall that is off, and anything that cannot be read, counts as open: then
all is as it was before this.

**Asking.** Only an administrator adds a rule, so the program starts itself once more as one, with
`--let-phones-in`. The name in Windows' question is then Quiblo and not a tool nobody knows. The second one runs
`netsh` twice, to remove the program's own rules and to add the one, and ends before a window is made. Whether it
worked is read from the rules again and not from how it ended.

**Order.** Nothing listens before the door is open. Listening is what makes Windows ask its own question.

**New crates.** `runas` (Apache-2.0), because `unsafe` is forbidden here and Windows' call for it is unsafe.
`windows-registry` (MIT or Apache-2.0) was in the program already.

## Files Touched

- `web/desktop/src-tauri/bridge/src/firewall.rs`, `web/desktop/src-tauri/src/firewall.rs`, `main.rs`, `build.rs`,
  `capabilities/main.json`, `Cargo.toml`, `Cargo.lock`
- `web/src/platform/platform.ts`, `desktop.ts`, `web/src/ui/phone.tsx`, `strings.ts`
- `web/test/platform/desktop.test.ts`, `web/test/ui/sources.test.tsx`
- `docs/FREEZE.md` Amendment 18, `docs/ACCEPTANCE.md`, `docs/LICENSES-DESKTOP.md`, `README.md`,
  `web/desktop/README.md`, `CHANGELOG.md`

## Risks & Rollback

- A rule left behind when Quiblo is uninstalled opens nothing: it names a program that is gone. How to remove it is in
  `web/desktop/README.md`.
- Rollback: revert the commit. A rule that was added stays and does what Windows' own yes does.
