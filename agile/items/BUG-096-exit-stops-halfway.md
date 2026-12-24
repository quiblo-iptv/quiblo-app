# BUG-096: leaving the television app can stop halfway

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Pressing Back twice on Home should forget who was watching and close the app. It could stop after the
first half and leave the viewer on the profile chooser with the app still open. For a guest it could stop
earlier still, with the guest removed and the stored choice of profile not cleared.

## Environment

- Platform: TV
- Screen: Home, Back twice; or changing profile as a guest
- Symptom: the chooser instead of a closed app

## Root cause

Both halves run in one coroutine, on a scope that belonged to the part of the screen drawn only while
there is a profile. The first half is what makes there be none, so it removed the scope it was running
on. Whether the second half got to run depended on which came first, the next frame or the next line.

## Scope

- The scope belongs to the whole gate, which is there before, during and after the change.

## Explicit Non-Scope

- The phone, which leaves by the system's own Back.

## Acceptance Criteria

- Back twice on Home always closes the app, for a guest as for anybody else.
