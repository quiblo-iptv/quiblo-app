# BUG-107: a profile opens on what the last one had chosen, and a merged category goes on filtering

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

1. Choose a category in Movies, then turn on *Merge categories* in Settings, or hide that category. Movies
   still shows only that category, and the control that would change it is gone.
2. Choose a category in Movies and switch profile. The next person's Movies opens on it, with the last one's
   search text in the field. Their Home has suggestions worked out from what somebody else watched, and the
   slider holds somebody else's titles, until the app is closed.

## Environment

- Platform: phone and TV
- Screen: Home, Movies, Series and Live
- Symptom: a list that is shorter than it should be, with no way to clear it; one person's choices shown to another

## Root cause

- The chosen category was kept as a name and never compared with the categories there are.
- These screens keep their state for as long as the app is open, so that moving between tabs is quick.
  Switching profile did not empty it. `BUG-095` was the same thing in Search.

## Scope

- A chosen category that is no longer offered is not chosen any more.
- A change of profile clears the category, the search text and the slider, and works the suggestions out
  again.

## Explicit Non-Scope

- Remembering a category for each profile. Nobody has asked for it.

## Acceptance Criteria

- No list is filtered by a category that cannot be seen.
- Nothing one profile chose or watched is on another's screens.
