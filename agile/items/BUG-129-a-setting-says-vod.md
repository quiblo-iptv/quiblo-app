# BUG-129: a setting on the television says "Vod"

Found on 2026-12-25 on an Android TV 16 emulator, while comparing the web app with this one.

## Problem & Motivation

Settings, *Editing categories for*, offered *Live*, *Vod* and *Series*. Everywhere else the television says *Movies*,
and *Vod* is what the code calls them. The three steps of *Buffering* came from the code in the same way.

## Environment

- Platform: TV
- Symptom: as above

## Root cause

Both rows made their labels out of the constant's name. `AC-NFR-08` keeps every word on the screen in
`strings.xml`, and CI looks for `kind.name`, which `it.name` gets past.

## Scope

- Both rows take their words from resources.

## Explicit Non-Scope

- The phone, which already does.

## Acceptance Criteria

- The row says *Live*, *Movies* and *Series*.
