# BUG-070 Implementation Plan

## Approach

1. `PlayerViewModel`: a `sitting` counter, incremented by `load` and by `onLeft`. Each coroutine that
   will prepare the engine captures it when launched.
2. `prepare(item, startedIn)` becomes suspending: it waits for `inForeground`, then returns without
   preparing when `startedIn` is no longer the sitting.
3. `load` keeps its job and cancels the previous one; `onLeft` cancels it and clears `prepared`.
4. `onStopped` and `onStarted` set `inForeground`; `onLeft` resets it, since no screen is watching.

## Files Touched

- `feature/player/.../PlayerViewModel.kt`
- `feature/player/.../PlayerLeftWhileOpeningTest.kt`
- `agile/items|plans|testing/BUG-070-*`, `CHANGELOG.md`

## Risks & Rollback

- Risk: a screen that never reports `ON_START` would hold every title at the gate. Both player
  screens observe the lifecycle and are sent the current state when the observer is added; `onLeft`
  resets the gate for the next one.
- Rollback: revert the commit.
