# BUG-146: "From the start" begins in the middle

Found while the buttons of a series' page were being changed for `FEAT-054`.

## Problem & Motivation

On Android TV, *From the start* on a series opened its first episode wherever that episode had last been left. For
somebody who wants to see a series again, that is usually its credits.

## Environment

- Android TV, 0.39.2 and before. LG, Samsung and computers said zero already.

## Root cause

The page passed no position to the player, and no position means "the stored one".

## Scope

- *From the start*, *Play* and *Watch again* on a series begin at the beginning of its first episode.

## Explicit Non-Scope

- The list of episodes. One that was left in the middle is still carried on with from there.

## Acceptance Criteria

- Leave the first episode in the middle, watch the second, then press *From the start*. The first begins at 0:00.
