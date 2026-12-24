# BUG-132: The last subtitle of one film stands over the next

Found on 2026-12-25, while comparing the web app with the television's.

## Problem & Motivation

Whoever leaves a film while somebody in it is speaking, with subtitles on, finds that line written over whatever they
play next. With subtitles off there, which is how a film starts, nothing ever takes it away.

## Environment

- Platform: Both. Seen on the television; the phone has the same player.
- Symptom: as above

## Root cause

The engine is released when a film is left, and when a film is followed by a channel. A released engine does not say that
its line has ended, and has nobody left to say it to. `Media3PlayerController` kept the line on purpose, to give it to a
view that is built later, and gave it to the next film's.

## Scope

- The lines go with the engine that produced them.

## Explicit Non-Scope

- Lines within one film, which the engine takes away itself.

## Acceptance Criteria

- Nothing said in one film is written over another, or over a channel.
