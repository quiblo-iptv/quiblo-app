# BUG-069: something published today is not in the app today

Reported by the owner on 2026-12-12, on 0.36.1.

## Problem & Motivation

A series gains an episode, or a film is published, and the app does not show it — not that
evening, and sometimes not for days. Nothing says why. The owner's words: every time the app is
opened, the splash should go and ask the server what is new; otherwise what is the splash for.

## Environment

- Platform: television and phone
- Version: 0.36.1
- Symptom: Recently Added, the browse tabs and search show the catalogue as it was at the last sync

## Root cause

- **The catalogue is only re-read by the scheduled sync, every four days** (`024`). Between two of
  them the only way to see a new title is the refresh button in Sources.
- **The splash never asked.** It spends its seconds warming the database (`028`), which is the
  catalogue as it was up to four days ago.
- **Asking more often was not affordable as written.** The merge rewrote every row it was handed
  — a sixty-thousand-row table and every index on it — whether or not anything had changed, and
  every write to that table re-runs every catalogue query on screen.

## Scope

- `LaunchSync` in `:core:data`: every source, merged, on every launch that shows the splash. Runs
  on its own scope; concurrent callers share one run; a failure is silent and leaves what is stored.
- Both splashes hold for it, up to their ceiling: the television's existing five seconds, and the
  same on the phone, whose splash was a fixed 2.3 seconds and is now that at the least.
- `ChannelDao.mergeForSource` writes only the rows that differ and says how many that was.
- `LaunchSync.checkOnReturn`: the same when an app left open comes back to the front, unless the
  last answer is under fifteen minutes old or the player is on screen. A phone keeps its process
  for days and a television is left on the app overnight, so most opens show no splash.

## Explicit Non-Scope

- The four-day scheduled sync. It stays, for the app that is never closed.
- An interval on launches. An interval is the defect; only returns have a floor.
- Asking while a film or a channel is playing.
- Episode lists: a series' episodes are already read from the provider each time it is opened.

## Acceptance Criteria

- A title the provider added since the last launch is in the catalogue after this one, with no
  button pressed: before the first screen when the provider answers inside the splash, and shortly
  after it when not.
- A launch that finds nothing new writes nothing to the channel table.
- An app left open for an hour and picked up again shows what was published in that hour.
- A provider that is down, or no network at all, delays the app by no more than the splash's
  ceiling and changes nothing stored.
- Ids, arrival dates, favourites and resume points survive, as they do for the scheduled sync.
