<!--
  Quiblo — a free, open source IPTV player.
  Copyright (C) 2026 The Quiblo Authors
  Licensed under the GNU General Public License v3.0 or later. See LICENSE.
-->

# Execution Plan — Quiblo for the desktop, LG webOS and Samsung Tizen

**Status:** approved for work by `FREEZE.md` Amendments 15 and 16.
**Date:** 2026-12-24.

## 1. What this is, in one paragraph

One web app, in `web/`, that looks like the television app and is driven like it: arrows, OK and Back, and
nothing else needed. It is packaged three times. **Tauri** wraps it as a desktop program for Windows, macOS and
Linux, so nobody has to host anything. **LG webOS** and **Samsung Tizen** run web apps by nature and get it as an
`.ipk` and a `.wgt`. A phone can stand in for the remote on all of them.

## 2. Why a second codebase, and what it does not mean

Neither television runs Kotlin for Android, and `PLAN.md` §6 item 7 already said what the answer would be: a
separate TypeScript codebase against the same data contract. The alternatives were looked at.

| Way | Why not |
|---|---|
| Compose for the web | Draws on a canvas through WebAssembly with garbage collection. That needs Chromium 119, which LG and Samsung both reached with their 2025 sets. LG's of 2020 has 68 and Samsung's 69 |
| Kotlin/JS for the core, something else for the screens | The core is JVM Kotlin: Room, OkHttp, `java.text`, `java.util.regex`. Making it multiplatform would rewrite, for new platforms, the half of the app that already works |
| A web page around the Android app | There is no such thing |

**The Kotlin app stays the reference.** A rule that exists there is ported with a comment naming the file it came
from, and with its tests. A bug found in one is a bug in both until somebody has looked.

## 3. What each platform needs

The app reaches its machine through one interface, `web/src/platform/platform.ts`.

| | Desktop (Tauri) | LG webOS | Samsung Tizen | A browser |
|---|---|---|---|---|
| Requests past the page's own origin | Rust | the packaged app has none | `access` in `config.xml` | only what the host allows |
| HLS | hls.js | the set's own player | AVPlay | hls.js |
| Raw MPEG-TS | mpegts.js | the set's own player | AVPlay | mpegts.js |
| MP4, MKV | the web view, which has no Dolby | the set's own player | AVPlay | the browser |
| Keys | a keyboard, a media remote | 461 is Back | `registerKey`, 10009 is Back | a keyboard |
| Phone as a remote | Quiblo Remote over Bluetooth (Windows), or a QR code and any phone's browser | Quiblo Remote over Wi-Fi | Bluetooth keyboard, from the phone app or Quiblo Remote | — |
| Phone for setting up | QR code | Quiblo Remote | Bluetooth keyboard | — |
| Oldest supported | WebView2, WebKitGTK 2.40, macOS 12 | webOS TV 5 (2020, Chromium 68) | Tizen 5.5 (2020, Chromium 69) | development only |

**Why there is no QR code on LG and Samsung.** Scanning a code opens a link, and something has to be listening
at the other end of it. LG's own staff say a webOS app cannot be a server, and Samsung documents no way to be one.
A server of ours in the middle would do it, and `FREEZE.md` §2 says there is none. Samsung accepts a Bluetooth
keyboard, and an Android phone can be one: that is Amendment 16.

**LG has a receiver of its own (Amendment 20).** The first real set showed two things. A phone that is paired as a keyboard
connects, and its keys go nowhere. And a service that is packed with an app may listen on the network after all, though
nothing of LG's says so. It is too little for a phone's browser, which wants a page and a door that stays open, and enough
for Quiblo Remote: `webos/service/` carries sealed messages, and `src/core/remote/` holds the conversation.

## 4. Structure

```
web/
  src/core/       parsers, Xtream, titles, catalogue, guide, history, suggestions, Quiblo Remote — no page, no player
  src/platform/   the machine: browser, desktop, webOS, Tizen
  src/player/     two engines: <video> with hls.js and mpegts.js, and Samsung's AVPlay
  src/ui/         the screens (Preact), the remote's focus, one stylesheet
  desktop/        Tauri: requests, the stream relay, the page for the phone
  webos/ tizen/   the manifest and icons of each, and LG's service for Quiblo Remote
  scripts/        packaging, and a made-up provider to develop against
```

`test/boundaries.test.ts` fails when a layer reaches across, as AC-NFR-06 does for the modules.

- **Preact** (4 kB, MIT) and not React: the slowest set this runs on has the memory of a phone from 2015.
- **The catalogue is in memory** and saved whole, one record for a source and kind, in IndexedDB. A row for each
  title takes a television minutes to write.
- **A dp is `100vw / 960`**, so one set of numbers serves both apps and every screen size.
- **The remote's focus is ours.** Each engine has a different idea of where *right* goes, and Chromium 68 has none.

## 5. Milestones

| Item | What | Done when |
|---|---|---|
| FEAT-045 | The web app | Every screen of the television app, driven by arrows alone, against the made-up provider |
| FEAT-046 | The phone as a remote | A browser drives the desktop app from a QR code; the phone app is a Bluetooth remote and keyboard |
| FEAT-047 | Desktop | An installer that plays HLS, MPEG-TS and MP4. `desktop.yml` makes it, and it has run on Windows only |
| FEAT-048 | LG webOS | An `.ipk` that `ares-package` accepts |
| FEAT-049 | Samsung Tizen | A `.wgt` ready to be signed |
| FEAT-053 | Quiblo Remote on LG | A phone drives Quiblo on a real LG over Wi-Fi, with Arabic letters |

## 6. Not here, and why

- **Local playlist files.** A television has no file picker. The desktop could, later.
- **Backup and restore.** The same reason. The desktop could, later.
- **Update checks on LG and Samsung.** Neither lets an app install another version of itself.
- **Chromecast, DRM, recording.** `FREEZE.md` §2 stands.

## 7. Risks

| Risk | What is done about it |
|---|---|
| One LG set to test on, and no Samsung | The packages are checked by LG's tool and against Samsung's schema, and the engines against fakes of the documented interfaces. **The README says what has run on what** |
| Samsung wants every package signed with the installer's own certificate | The `.wgt` is published unsigned with the steps to sign it. Nobody else's certificate can do it |
| Dolby sound in a desktop web view | It says the format is not supported, rather than playing silently |
| Two codebases drift | The conventions above; a ported file names its original |
