# FEAT-052 Implementation Plan

## Approach

**One language, written twice.** `:core:remote` is plain Kotlin without a radio: `PhoneSide` and `QuibloSide` are the two
ends of one conversation, `QuibloReceiver` is a Quiblo with several phones. `bridge/src/remote.rs` is the same for the
desktop. Both are tested against one recorded conversation, so they cannot drift apart.

**Bluetooth Low Energy, with a service of our own.** Quiblo offers it and the phone looks for it. No message is longer
than 157 bytes, so none is ever cut in two. Android's own pairing is not used: it would put the television into the
phone's settings, and it says nothing about *which* app is at the other end.

**Letting a phone in.** Both sides make a key for this once (P-256). The phone sends a promise of its key before it sees
Quiblo's, so nobody between them can look for a key that gives the same number. The six digits come from all of it. What
is kept is one shared secret per pair, encrypted by the system on each side. Every connection derives fresh keys from it
(HKDF-SHA256), and every press is sealed with a counter (ChaCha20-Poly1305).

**On the television** a press goes to Quiblo's own window as the key of a remote, and text goes into the field the remote
is on. **On the desktop** both go to the page as they do from the QR code's remote.

**The phone app** has one state (`RemoteLink`) and four pages: find, compare, remote, keyboard. The last Quiblo that was
used connects by itself. Typing is sent as the difference to what was there before, so that autocorrection works.

The phone's theme and the list of licences moved from `:app` and `:feature:settings` to `:feature:designsystem`, because
two phone apps draw with them now.

## Files Touched

- `core/remote`, `core/datastore` (`EncryptedRecord`)
- `app-tv`: `remote/`, `ui/remote/`, `ui/common/TvTyping.kt`, settings, manifest
- `web/desktop/src-tauri`: `bridge/src/remote.rs`, `bluetooth.rs`, `no_bluetooth.rs`; `web/src/ui/remote-app.tsx` and
  `receiver.ts`
- `app-remote`, `feature/designsystem`
- `.github/workflows`: the third APK, the version of three apps, and the permission gate. The gate read only entries
  written on one line, and would have passed over `BLUETOOTH_SCAN`. It reads all of them now.
- `tools/brand_vectors.py` draws the new icon. It had a line break inside four strings and could not run. Mended.
- `docs/`, `README.md`, `agile/`, `CHANGELOG.md`

## Risks & Rollback

- Some televisions have a Bluetooth chip that cannot be found by a phone. The page says so, and the keyboard is left.
- Rollback: take the APK out of the release and the row out of Settings. Nothing else depends on it.
