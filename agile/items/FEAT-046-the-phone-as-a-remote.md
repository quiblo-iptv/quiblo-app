# FEAT-046: the phone as the remote

Asked for by the owner on 2026-12-24: a QR code that links the phone, so that it drives the app as a remote. And
then: the remote may also simply be Bluetooth.

## Problem & Motivation

A television's remote has four arrows and no letters, and it is under a cushion. The phone is in the hand and has
a keyboard. On LG and Samsung an app cannot be reached by a phone at all, so there a QR code cannot work, and a
Bluetooth keyboard is the one thing both already know how to use.

## Scope

- **The phone app, Settings, Phone as a remote**: arrows, OK, Back, Home, Esc, play, rewind, forward, volume and
  mute, held down to repeat, and a field that types a whole address at once. It offers itself as a Bluetooth
  keyboard, connects again to a set it knows, and lets go when the screen is left.
- **The desktop app** shows a QR code. The page it opens is the remote in the phone's browser.

## Explicit Non-Scope

- A QR code on LG and Samsung. A page there cannot answer a connection.
- Letters that no key types. A keyboard sends keys and not letters, so only what a US keyboard has can be sent,
  and a text with anything else is refused whole.
- Keeping the connection with the app in the background. Android ends it.
- Moving a mouse pointer.

## Acceptance Criteria

- AC-REMOTE-01 to AC-REMOTE-06.
