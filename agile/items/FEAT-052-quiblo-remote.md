# FEAT-052: Quiblo Remote

Asked for by the owner on 2026-12-25: the remote and the keyboard in one small phone app of its own, published beside
the others. And: not through the Bluetooth keyboard receiver of the television, but through one that Quiblo has itself,
which gets a plain stream of what was pressed and typed.

## Problem & Motivation

There were two ways to use a phone as the remote (`FEAT-046`), and each stopped somewhere. The QR code needs a network
that lets the phone through: a firewall, a guest Wi-Fi or a browser without the permission for the home network is
enough to end it. The Bluetooth keyboard needs none of that, but it sends keys and not letters, so it cannot write
Arabic, and it presses whatever is open.

## Scope

- `:app-remote`, an Android app for phones: the arrows, OK, Back, play, seek, volume, mute, channels, and a field whose
  text appears on the television while it is typed, in any language.
- A Bluetooth receiver inside Quiblo on Android TV and in the desktop program on Windows, with a page in Settings that
  lets a phone in and forgets it.
- Pairing by a number that has to be on both screens. After that it connects by itself.
- Its APK in every release, signed with the same key.

## Explicit Non-Scope

- LG and Samsung. The app has the Bluetooth keyboard for them, on a page of its own.
- iPhones. The QR code is there for them.
- Linux and macOS as receivers. The QR code is there for them as well.
- Turning the television on, or driving anything but Quiblo.

## Acceptance Criteria

AC-REMOTE-08 to 12 in `docs/ACCEPTANCE.md`. The rules it changes are `docs/FREEZE.md` Amendment 19.
