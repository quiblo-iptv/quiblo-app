# BUG-120: a password in a playlist's name, and a group called `#extgrp:Kids`

Found on 2026-12-25 by reading, while writing the same rules for the web app.

## Problem & Motivation

Two small ones about reading a playlist.

- A playlist added without a name is called after its file. When the address ends in `?…` with a `/` in it, the name
  became whatever follows that `/`, and in such an address that can be the end of the password. It is then on the
  screen, in Settings, in front of whoever is in the room (AC-XT-04).
- A playlist that writes `#extgrp:Kids` in small letters has a category called `#extgrp:Kids`.

## Environment

- Platform: phone and TV
- Source: M3U

## Root cause

- The last part of the address was taken before what is after the `?` was cut off.
- The directive is recognised in any case, and was cut off in capitals only.

## Scope

- Both, in the order and the way they should have been.

## Explicit Non-Scope

- Names already given. A source can be renamed where it is changed.

## Acceptance Criteria

- Nothing after the `?` of an address is ever in a source's name.
- `#EXTGRP:` and `#extgrp:` name the same category.
