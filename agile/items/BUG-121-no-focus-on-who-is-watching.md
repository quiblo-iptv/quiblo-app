# BUG-121: on a new television the remote is on nothing

Found on 2026-12-25 on an Android TV 16 emulator, while comparing the web app with this one.

## Problem & Motivation

After the first launch's pages comes *Welcome to Quiblo*, with *Add profile* and *Guest*. Neither is selected, and
OK does nothing until an arrow has been pressed. It is the last page before the app itself.

## Environment

- Platform: TV
- Precondition: no profile yet
- Symptom: AC-TV-02, a screen without focus

## Root cause

Focus was asked for on the first profile's tile, and only when there was one. For a first run the code said that
the row gives focus to its first tile by itself. It does not.

## Scope

- *Add profile* gets the focus while nobody is there, and the first person does as soon as they are.
- The tiles stand by their tops. *Guest* has a second line and stood higher than *Add profile*.

## Explicit Non-Scope

- The tiles otherwise.

## Acceptance Criteria

- The page opens with a tile selected, on a first run and on every other.
- The circles are on one line.
