# BUG-128: Right on the last result jumps up to Advanced

Found on 2026-12-25 on an Android TV 16 emulator, while comparing the web app with this one.

## Problem & Motivation

A search that finds a few titles leaves room beside them. Pressing Right on the last one took the remote up to
*Advanced*, or to the live switch, instead of staying where it was.

## Environment

- Platform: TV
- Symptom: as above, on any row that does not fill the screen and has a control up to its right

## Root cause

Compose looks for the nearest thing to the right anywhere on the screen, and nothing said that a row ends.

## Scope

- Left and Right stay in a row of posters, in every list that has them.

## Explicit Non-Scope

- Up and Down, which leave a row as before.

## Acceptance Criteria

- Right on the last title and Left on the first do nothing.
