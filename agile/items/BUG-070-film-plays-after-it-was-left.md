# BUG-070: a film left while it was opening plays behind the catalogue

Reported by the owner on 2026-12-12, on 0.36.1. Seen once; a second attempt did not reproduce it.

## Problem & Motivation

The owner backed out of a film and was searching for another when the first film's sound came on
behind the search. There is no screen to stop it from: the player is gone.

## Environment

- Platform: television (the same opening code runs on the phone)
- Version: 0.36.1
- Symptom: audio from a title whose player screen has been left

## Root cause

- **Opening a title is a coroutine that nothing stopped.** `PlayerViewModel.load` waits on the
  database, the keystore and, for a film, a request to the panel for its subtitle list — then
  prepares the engine, which starts playing at once. On the television the ViewModel belongs to the
  activity, so pressing back did not cancel it. `onLeft` emptied the engine; the coroutine finished
  a moment later and filled it again.
- **It needs back to land inside that wait**, which is a second or so on a slow panel and nothing
  on a fast one. That is why it happened once.
- The same door was open in three more places, each a wait followed by a prepare: a panel subtitle
  being fetched, a picked subtitle file being copied in, and one being removed.
- **Home instead of back** had the mirror fault on both apps: the screen paused an engine with
  nothing in it yet, and the film then started in the background.
- **Two titles pressed quickly** raced: both openings ran to the end and the slower answer played.

## Scope

- Every prepare after a wait checks that it still belongs to the current sitting — one per `load`,
  ended by `onLeft` — and prepares nothing otherwise. `load` and `onLeft` also cancel the opening
  in flight.
- A prepare waits for the screen to be in the foreground.

## Explicit Non-Scope

- The engine's own retries and watchdogs: `onLeft` already cancels them.
- The phone's back press, which clears the ViewModel and its scope and never had this fault.

## Acceptance Criteria

- Back pressed at any moment while a title is opening leaves silence, and the same title opens
  normally when chosen again.
- Home pressed while a title is opening plays nothing until the app is back in front.
- Of two titles chosen in quick succession, the second plays.
