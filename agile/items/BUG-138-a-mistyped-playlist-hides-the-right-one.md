# BUG-138: After a mistyped playlist, the right one is loaded and never shown

Found on 2026-12-25, trying the released 0.37.0 on an emulator before updating it.

## Problem & Motivation

Type the address of a playlist wrongly, see it fail, add it again rightly. *Loaded 780 channels*, and every screen says
that the playlist has no films or series in it.

## Environment

- Platform: television, phone and web
- Version: 0.37.0 and before
- Symptom: as above, until the mistyped one is removed in *Playlists and accounts*

## Root cause

A source whose first load failed is kept, so that it can be tried again or put right. The screens show the first source
there is, and that was it.

## Scope

- The source on the screens is the first that has ever loaded, and the first of all only when none has.

## Explicit Non-Scope

- Choosing between several sources, which is post-v1.
- Removing the failed one. The viewer may want to correct it.

## Acceptance Criteria

- With a failed source in front of one that loaded, the one that loaded is shown.
- A source that loaded once and fails today stays on the screens.
