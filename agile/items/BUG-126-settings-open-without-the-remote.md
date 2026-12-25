# BUG-126: Settings and the playlists open with the remote on nothing

Found on 2026-12-25 on an Android TV 16 emulator, while comparing the web app with this one.

## Problem & Motivation

Settings opened with nothing marked, and so did *Playlists and accounts*. The first press went on finding something to
stand on, so a viewer pressed twice for everything. Coming back from the playlists opened Settings afresh, on the
*Profile* half and not on *App*, where the playlists are opened from.

## Environment

- Platform: TV
- Symptom: as above, every time

## Root cause

- Settings never asked for the focus.
- The playlists asked for it on every change but the first. That was right while they were a tab, where taking the
  remote would have pulled it off the bar, and was left behind when they moved into Settings.
- Opening the playlists takes Settings away, and nothing remembered where the viewer was.

## Scope

- Settings opens with the remote on *Profile*, and back from the playlists on *Manage*.
- The playlists open with the remote on their first control.

## Explicit Non-Scope

- Going back to the gear when Settings close. The bar keeps the tab, as it always has.

## Acceptance Criteria

- One press does something in both screens as soon as they open.
- Back from the playlists lands on what opened them.
