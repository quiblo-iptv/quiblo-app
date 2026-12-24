# BUG-122: the first heading of Home is written through the word *quiblo*

Found on 2026-12-25 on an Android TV 16 emulator, while comparing the web app with this one.

## Problem & Motivation

Without a TMDB key there is no slider on Home. The first row then starts at the top of the panel, under the bar that
floats there: its heading and the word *quiblo* are drawn over each other, and neither can be read.

## Environment

- Platform: TV
- Precondition: no TMDB key, or a key and nothing featured yet
- Symptom: the heading of the first row behind the bar

## Root cause

The list leaves out its room at the top when it has a header, because the slider is meant to reach the top. Home
always gives it one, and it was empty when there was no slider.

## Scope

- Without a slider, Home leaves the bar's height free.

## Explicit Non-Scope

- Home with a slider, and the pages whose bar does not float.

## Acceptance Criteria

- The first heading is below the bar, with a slider and without.
