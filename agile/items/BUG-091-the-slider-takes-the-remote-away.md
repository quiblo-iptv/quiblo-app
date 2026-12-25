# BUG-091: the slider on Home takes the button away from under the remote

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A viewer rests on *Play* on the big slider and reads what the film is about. After at most eight seconds
the slider moves on, and nothing is selected any more. Pressing the heart does the same at once, and
jumps back to the first title besides.

## Environment

- Platform: TV
- Source kind: any, with a Movie Database key
- Symptom: the highlight disappears from the slider's buttons

## Root cause

- **The buttons belong to the title and fade with it.** The next title brings its own, and the ones the
  remote was on are removed.
- **A filled heart is a new title to the slider.** It fades to a second copy, so the same thing happens.
- **A filled heart is a new list too**, and the slider starts a new list from its first title.

## Scope

- The slider holds still while the remote is on a title's own buttons, and goes on when it leaves.
- Filling a heart changes nothing but the heart.

## Explicit Non-Scope

- The dots and the refresh button. They are the slider's own and were never taken away.

## Acceptance Criteria

- The remote stays where it was put, and *Play* plays the title on screen.
