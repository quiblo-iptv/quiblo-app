# BUG-089: leaving the screen while an edited account is checked keeps the change, right or wrong

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A viewer edits a source, mistypes the address and saves. The check takes a while, and they press back.
The wrong address and password are now the source's own. Nothing was said, and the next refresh fails on
an account that was working.

## Environment

- Platform: both
- Source kind: any
- Symptom: a source that stops refreshing after an edit nobody saw finish

## Root cause

An edit is written first, checked by a refresh, and put back if the refresh fails (`BUG-042`). Leaving the
screen cancels all of it, and the putting back was one of the things cancelled. For playlists there was
one step more: `HttpContentFetcher` turned the cancellation into a failure of the server.

## Scope

- An edit is put back unless the refresh succeeded, whatever stopped it, a cancellation included.
- `HttpContentFetcher` passes a cancellation on, as the Xtream and Movie Database clients do.

## Explicit Non-Scope

- Finishing the check after the viewer has left. There is no screen to give the answer on.

## Acceptance Criteria

- After an edit, a source has either the change the panel accepted or what it had before.
