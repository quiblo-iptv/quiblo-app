# BUG-134: One title straight after another, and the first is not written down

Found on 2026-12-25, reading how the player remembers what is playing.

## Problem & Motivation

The next episode opens over the one before it. Nothing stops in between, and two things went wrong there:

- The episode before was never counted as watched. *You may like* is made from what was watched, so of an evening of six
  episodes it knew about the last.
- Until the next one had been read from the database and given to the engine, the place of the one before was written
  down under the next one's name, season and episode number. That is a moment, or as long as the app is in the background.

## Environment

- Platform: phone and TV
- Symptom: *Continue watching* with the wrong episode under a place, and suggestions that miss what was watched

## Root cause

`load` said what was playing before it was, and it forgot whether the one before had been written down without writing it.

## Scope

- Opening a title over another writes the one before down first.
- What is playing changes when the engine is given it.

## Explicit Non-Scope

- The web app, which has one object for each title and none of this.

## Acceptance Criteria

- After the next episode has opened, the one before has its place and has been counted once.
- No place is written under a title that has not been given to the engine.
