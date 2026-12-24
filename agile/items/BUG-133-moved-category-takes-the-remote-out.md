# BUG-133: Moving a category to the top takes the remote out of the list

Found on 2026-12-25, while comparing the web app with the television's.

## Problem & Motivation

*Categories* in the television's settings has arrows to put them in order. Two things went wrong with them:

- Moved to the top, or to the bottom, a category threw the viewer out: the list shut and the remote was on *Live*, three
  rows above. The top is where most of what is moved is going.
- Moved past the edge of the box, the category went out of sight. The presses still moved it, and nothing on the screen
  said so.

## Environment

- Platform: TV
- Symptom: as above

## Root cause

An arrow with nowhere to go is not drawn. The one just pressed was taken away with the remote on it, focus was nowhere,
and the box takes that for a viewer who has walked out of it and shuts.

A list scrolls to what the remote goes to. Here the remote stays on its row and the row goes.

## Scope

- The arrow that has the remote stays until the other one has it.
- The box scrolls after a row that is moved.

## Explicit Non-Scope

- The phone, where categories are moved by finger.

## Acceptance Criteria

- At either end the remote is on the arrow that leads back, and the list is open.
- The category that is being moved is always in sight.
