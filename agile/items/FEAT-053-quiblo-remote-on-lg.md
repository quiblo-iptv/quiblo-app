# FEAT-053: Quiblo Remote on LG

Asked for by the owner on 2026-12-25, with their own LG in front of them: Quiblo Remote has to work there as well.

## Problem & Motivation

`FEAT-052` left LG to the Bluetooth keyboard, because LG lets an app use Bluetooth only from webOS TV 24 on. Tried on a
set from 2021 (webOS TV 6), the keyboard is no way at all. The set does not show phones in its Bluetooth list. Paired from
the phone's side it connects, and the television then takes no key from it. So an LG had no phone remote.

## Scope

- A receiver for Quiblo Remote inside Quiblo on LG, over the network at home.
- Quiblo Remote finds it in the same list as the others, with the same number to compare, and connects by itself after.
- Everything the app does elsewhere: arrows, OK, Back, play, seek, channels, and text in any language.

## Explicit Non-Scope

- Samsung. It documents no way for an app to listen, and there is no set to find out on.
- The volume. Quiblo on LG has no say over it, so the buttons for it are not shown there.
- Setting up an LG by the QR code. A phone's browser needs more than this gives.
- Android TV and Windows over the network. Bluetooth works there and asks for less.

## Acceptance Criteria

AC-REMOTE-13 to 15 in `docs/ACCEPTANCE.md`. The rules it changes are `docs/FREEZE.md` Amendment 20.
