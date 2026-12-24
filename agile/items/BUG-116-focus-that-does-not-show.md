# BUG-116: the remote is on a button, and nothing shows it

Found on 2026-12-24 on an Android TV 16 emulator, while building FEAT-044.

## Problem & Motivation

Open a page whose first button takes the focus as the page appears. Now and then the button has it and does
not show it: no border, no brighter background. The remote looks dead until an arrow is pressed.

## Environment

- Platform: TV
- Screen: any with a chip or a row as its first control; seen on the first launch's playlist page
- Symptom: AC-TV-02, focus that cannot be seen

## Root cause

`TvChip` and `TvFocusRow` learned about focus by listening for the moment it arrives. The page asks for focus
in the frame it is composed in, and the listener starts later in that same frame. What it missed was not
repeated.

## Scope

- Both controls ask whether they have the focus, which is true whenever it is asked.

## Explicit Non-Scope

- The other places that listen the same way: sixteen files of the television's own screens still do. They
  were not checked one by one, and are the place to look if this is seen again.

## Acceptance Criteria

- The first control of a page shows its border as soon as the page is there.
