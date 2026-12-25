# FEAT-053 Implementation Plan

## Approach

**A service that only carries.** A web page cannot listen on a network. A JavaScript service that is packed with the app
can, on a set nobody opened up: tried first with a throwaway app, which heard a broadcast and took a call. So
`web/webos/service` answers *is there a Quiblo* on UDP port 41926 and takes calls on a port that is another one each time.
It passes messages between the call and the page and knows nothing of what is in them.

**The same conversation, a third time.** `web/src/core/remote` is `:core:remote` in TypeScript, held to the same recorded
conversation as the Kotlin and the Rust. Curves and hashes are the browser's own. ChaCha20-Poly1305 no browser has, so it
comes from `@noble/ciphers` (MIT, no dependencies).

**One length byte.** Bluetooth keeps messages apart and TCP does not, so each has its length before it. An empty one says
*still here*, every three seconds. That is how either end notices that the other is gone.

**The phone has two radios.** `RemoteLink` takes both and does not care which one found a Quiblo. `HomeQuibloRadio` is the
new one. Its sockets are held to the Wi-Fi, because a phone whose Wi-Fi has no internet sends everything else over the
mobile network. A radio that goes off ends its own calls and leaves the other's alone.

**While Quiblo is in front.** The page tells the service to open and to close, on `visibilitychange`. The service ends by
itself when nobody has asked anything of it.

## Files Touched

- `web/webos/service`, `web/scripts/package-webos.mjs`
- `web/src/core/remote`, `web/src/platform`: `webos-remote.ts`, `webos.ts`, and `press.ts`, which was in `desktop.ts`
- `web/src/ui`: the page and the row in Settings say *Wi-Fi* there. A field that a phone types into does not open the
  television's own keyboard.
- `core/remote`: `HomeProtocol.kt`
- `app-remote`: `link/HomeQuibloRadio.kt`, `link/HomeNetwork.kt`, `RemoteLink`, the first page, the manifest
- `.github/workflows/ci.yml`: the permission gate
- `docs/`, `README.md`, `agile/`, `CHANGELOG.md`

## Risks & Rollback

- LG does not promise that a service may listen. If a year of sets does not let it, the page says so.
- A guest network, or a router that keeps its devices apart, keeps the two apart. The page says so.
- Rollback: take the service out of the package. The page then has no remote, and the row leaves Settings.
