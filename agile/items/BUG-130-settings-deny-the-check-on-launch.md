# BUG-130: Settings say that Quiblo never checks for an update by itself

Found on 2026-12-25, while comparing the web app with the television's.

## Problem & Motivation

*Updates* on the television said "Quiblo does not check on its own". Two rows above it is *Check on launch*, which is
on unless somebody turned it off, and does exactly that. What the app sends out and when is a thing to be right about.

## Environment

- Platform: TV
- Symptom: as above

## Root cause

The line is older than the check on launch (`029` #7) and was not read again when that came.

## Scope

- The line says what the button does and nothing about the rest.

## Explicit Non-Scope

- The check itself, and that it is on by default.

## Acceptance Criteria

- No line in Settings contradicts another.
