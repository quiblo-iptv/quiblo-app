# BUG-076: opening a very long series closes the app on Android 11

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A daily programme passes a thousand episodes in three years. On Android 11, opening one closes the app,
every time.

## Environment

- Platform: both, on Android 11 (API 30), the oldest this app supports
- Source kind: Xtream
- Symptom: the app closes on the way into a series of more than about 997 episodes

## Root cause

To offer Resume, the series screen asks which of its episodes was watched last, and names every one of
them in an `IN (…)`. SQLite allows 999 variables in a statement up to version 3.32, and Android 11
carries 3.28. The thousandth throws, in a coroutine nothing catches. Android 12 raised it to 32,766.

Writes to this database have always been batched for this reason (`AC-PL-05`). This read was not.

## Scope

- The question is asked in batches of 900, and the latest of the answers is the answer.

## Explicit Non-Scope

- The other queries that name keys. They are given one screen's worth of titles.
- Asking by series instead of by episode. Rows from before version 8 do not name their series, and an
  episode the provider has since removed would be offered.

## Acceptance Criteria

- A series of two thousand episodes opens on Android 11 and resumes at the episode last watched.
