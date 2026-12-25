# FEAT-047 Implementation Plan

1. `web/desktop/src-tauri/bridge`: everything over a network, with no window in it, so that its tests need neither a
   web view nor Tauri. `request.rs`, `relay.rs`, `phone.rs`, `key.rs`, `home.rs`.
2. `web/desktop/src-tauri`: the window and its eight commands.
3. `web/src/platform/desktop.ts`: the other half of each command.
4. `web/scripts/crates.mjs` and `docs/LICENSES-DESKTOP.md`: what is inside, as `licenceInventory` does for Android.

Found while driving it from a phone, and mended here: text sent to a field that had been opened with OK was lost, since
only a field that was selected listened for it. And a computer whose web view is damaged was shown nothing at all; the
page with the cure now opens in its browser.

Risks: it has run on Windows 11 and nowhere else.

Rollback: revert. No Kotlin depends on it.
