# BUG-071: a list that did not arrive erases the one that is stored

Found on 2026-12-24 while reading the code before the next round of work. Not reported by anybody,
and hard to report: the films are gone after a launch, and back after another.

## Problem & Motivation

Since `BUG-069` every launch asks every provider what it has and folds the answer into the stored
catalogue, and a title missing from the answer is removed. Two failures were being read as answers:

- the panel's film or series list timing out, answering 502, or arriving cut off;
- a playlist whose connection dropped part-way through the download.

Each deleted what it had failed to mention. The favourites and resume points survive, since they are
keyed by the title's own identity, but until the next good sync there is nothing on screen for them
to belong to.

## Environment

- Platform: both
- Source kind: Xtream for the first, M3U by URL for the second
- Trigger: any refresh, and since `0.36.2` every launch and return
- Symptom: no films, or no series, or half the channels, with the refresh reported as a success

## Root cause

- **`XtreamSource.optionalBatch` treated every error but a block as "this account has none".** The
  allowance was written for a panel that 404s on films, which is an answer. A timeout is not one.
  `BUG-033` fixed the same mistake for the category lists and left the lists themselves.
- **`HttpContentFetcher` could not tell a dropped line from the end of the file.** When the download
  fails while the parser is still behind it, the stream ends as a finished one does. Measured with
  the real fetcher and parser and a connection cut at half of 60,000 channels: 17 of 30 loads
  reported success with 10,000 to 25,000 channels.

## Scope

- A film or series list that fails for any reason but 404 is reported as unread, and nothing of that
  kind is deleted. Live is still brought up to date.
- A playlist download that ended in an error is a failure, whatever had been parsed by then.
- An account with nothing but films whose film list fails reports that failure rather than "empty".

## Explicit Non-Scope

- Telling the viewer that one list was not read. The refresh still says how many entries it stored.
- The category lists, which fail the whole load since `BUG-033`.
- A server that closes an unmeasured download cleanly half way. Nothing on the wire says so.

## Acceptance Criteria

- Film list fails, live answers → the stored films stay, and live is updated.
- Film list answers 404 → the stored films are removed, as before.
- A playlist cut off during the download leaves the stored catalogue untouched.
