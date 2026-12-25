# BUG-090: the television closes on opening Home when two popular titles match one film

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

With a Movie Database key, Home has a row of the most popular films. When two of them have the same name,
a film and its remake, and the provider's title has no year, the app closes as Home opens. It does so
every time, until the ranking changes a day or two later.

## Environment

- Platform: TV
- Source kind: any, with a Movie Database key
- Symptom: a crash on opening Home

## Root cause

Both places in the ranking match the same title in the catalogue, so the row held that tile twice. The
row's list needs each of its keys to be different and throws when two are equal. The phone's Home drops
the second one, with a comment that says why. The television's did not.

## Scope

- A tile is in a row once, and the first place keeps it.

## Explicit Non-Scope

- Which of the two films the provider's title is. Nothing in it says.

## Acceptance Criteria

- Home opens whatever the ranking holds.
