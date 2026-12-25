<!--
  Quiblo — a free, open source IPTV player.
  Copyright (C) 2026 The Quiblo Authors
  Licensed under the GNU General Public License v3.0 or later. See LICENSE.
-->
# Quiblo for desktops

The web app of `web/` in a window of the system's own web view, made with [Tauri](https://tauri.app). The Rust half in
`src-tauri` does only what a page cannot: it asks a provider for lists, passes streams and pictures through
(`127.0.0.1` only, behind a key made at each start), and serves the page a phone opens from the QR code.

## Build it

Needed: Node 22 or later, Rust 1.92 or later, and what Tauri needs on
[your system](https://tauri.app/start/prerequisites/): the C++ Build Tools on Windows, Xcode's command line tools on
macOS, `libwebkit2gtk-4.1-dev` and its friends on Linux.

```
cd web && npm ci
cd desktop && npm ci
npm run dev      # the app from Vite, in the window
npm run build    # an installer
```

The installer is in `src-tauri/target/release/bundle/`. Each system builds its own and none builds another's:
an `.exe` on Windows, a `.dmg` on macOS, a `.deb`, an `.rpm` and an AppImage on Linux. The version is the one in
`web/package.json`.

Nothing is signed with anybody's certificate, so Windows and macOS warn before they open it the first time.

## Test it

```
cd src-tauri
cargo test --workspace
cargo clippy --workspace --all-targets -- -D warnings
```

In a debug build `QUIBLO_PHONE_ADDRESS=127.0.0.1` serves the phone's page to this computer alone. Otherwise it is
served on the home network. Windows keeps phones away from it until a rule in its firewall lets them in, so the program
asks for that rule before it shows the first code: it starts itself once more as an administrator, with
`--let-phones-in`, adds a rule for itself and for devices on the same network, and ends. A copy in another folder is
another program to Windows and asks again. To take the rule away:
`netsh advfirewall firewall delete rule name=Quiblo`, as an administrator.

## Quiblo Remote

On Windows the program is a Bluetooth receiver of its own for the phone app Quiblo Remote: `src/bluetooth.rs` is the
radio, and `bridge/src/remote.rs` is what the two say to each other. It is the same language as `:core:remote` speaks in
Kotlin, and both are tested against one recorded conversation. The radio is on only once a phone is known, or while the
page for a new one is open. On Linux and macOS nobody has written it yet (`src/no_bluetooth.rs`), and the QR code is
there.

## The frame of the window

On Windows and Linux the app draws the top of its window itself (`web/src/ui/frame.tsx`) and the program does what was
pressed there (`frame` in `main.rs`). It lies over the screens and takes no room. On macOS the system draws it.

## It does not open

The window is drawn by a part of the system. When that part is missing or damaged, Quiblo opens this page in your
browser instead of a window.

- **Windows**: Settings, Apps, Installed apps, *Microsoft Edge WebView2 Runtime*, the three dots, Modify, then Repair.
  If it is not in the list, install it from [Microsoft](https://developer.microsoft.com/microsoft-edge/webview2/).
- **Linux**: install WebKitGTK 4.1. It is `libwebkit2gtk-4.1-0` on Debian and Ubuntu.

## Icons

`npm run icons` draws all of them, the televisions' too, from `web/icons/quiblo.svg`. They are committed.

## What has been tried

Windows 11. The macOS and Linux builds are made by the same workflow, and nobody has opened one yet.
