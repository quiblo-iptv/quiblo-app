# BUG-077: seasons and episodes the provider has are not shown

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A series is in its fourth season and the app shows three. Another is missing two episodes in the middle
of a season. A third shows nothing at all. Every one of those episodes is in the provider's answer.

## Environment

- Platform: both
- Source kind: Xtream
- Symptom: missing seasons, missing episodes, or a second *Season 1* holding the first one's episodes

## Root cause

Four readings of `get_series_info` and `get_vod_info`, each too strict or too trusting:

- **The panel's list of seasons was taken as complete.** Panels fill it separately from the episodes,
  and it falls behind. Episodes of a season it did not list were read and then dropped.
- **A listed season with no number became season 1**, beside the real one.
- **`"info": []` lost the thing around it.** PHP encodes an empty map as an empty list, so an episode
  with nothing to say about itself failed to parse and was skipped. On a film, the whole answer was.
- **Episodes sent as a list of lists were all skipped.** Same cause: a PHP map with seasons numbered
  in sequence from zero is encoded as a list.

## Scope

- Seasons are the listed ones, in the panel's order, then any other that has episodes.
- A listed season with no number is ignored; its episodes, if any, are found by their own season.
- Anything but an object in place of `info` or `movie_data` reads as absent.
- One list to a season is read.

## Explicit Non-Scope

- Seasons listed with no episodes. They are still shown, empty, as before.

## Acceptance Criteria

- Every episode in the answer is on the series' screen, once, under its own season.
