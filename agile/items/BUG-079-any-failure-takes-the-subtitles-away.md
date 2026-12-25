# BUG-079: a dropped connection takes the subtitles with it

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A film is playing with subtitles. The connection drops for a moment. The film comes back without them,
and a notice says the subtitle could not be loaded. There was nothing wrong with it.

## Environment

- Platform: both
- Source kind: any
- Symptom: subtitles off, and blamed, after any playback error

## Root cause

`BUG-045` gave the player a safety net: when the engine fails with a subtitle showing, switch subtitles
off and carry on. The engine reports a subtitle's failure as the whole item's, so the net caught every
failure alike, and asked only whether a subtitle was showing. On a poor connection that is every time.

It also hid the real error from the retry that follows, which starts by waiting a moment.

## Scope

- The net answers a failure that is the subtitle's: one whose error is the very one a subtitle's load
  ended with. A fault inside the engine that names no stream still counts, as it may be the subtitle.
- Every other failure is retried as it is with subtitles off, and they are still there afterwards.

## Explicit Non-Scope

- How many times the engine asks for a file before it gives up.

## Acceptance Criteria

- After a drop in the connection, the film resumes with its subtitles showing and no notice.
- A film whose subtitle will not load still plays without it, and says so (`BUG-045`).
