# BUG-094: merging the seasons after watching an episode empties the list

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Watch an episode of season 3, come back to the series, and switch **Merge seasons** on. The screen says
the series lists no episodes. Turning the order over instead opens a different season from the one that
was open. Leaving the series and opening it again puts both right.

## Environment

- Platform: TV
- Screen: series detail, after returning from an episode of any season but the first
- Symptom: an empty episode list, or the wrong season

## Root cause

The season to return to is worked out once, as a position in the row of seasons, and remembered for the
series and the episode. Merging leaves one season in the row, and the remembered position is still the
third. The choice was reset when the arrangement changed, but it was reset to that same old position.

## Scope

- The season of the episode the viewer came back from is looked for again in the new arrangement.

## Explicit Non-Scope

- Following a season the viewer picked by hand through a change of order. As before, that change starts
  from the season they came back to, or from the first.

## Acceptance Criteria

- Merging shows every episode, wherever the viewer had come back from.
- Turning the order over stays on the season of the episode just watched.
