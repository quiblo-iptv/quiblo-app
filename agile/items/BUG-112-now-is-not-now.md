# BUG-112: the guide calls a programme *Now* that has not begun

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Long press a channel on the phone at seven, when its guide has nothing until eight. The sheet says *Now*, the
eight o'clock news, *20:00 to 21:00*, and an empty bar under it.

## Environment

- Platform: phone
- Screen: a channel's guide, opened with a long press
- Symptom: *Now* over something later

## Root cause

The sheet is given the first two programmes that have not ended. The first was called *Now* for being first.

## Scope

- *Now* is a programme that is on. With nothing on, the sheet starts with *Next*.

## Explicit Non-Scope

- Filling the hole. The provider did not send what is in it.

## Acceptance Criteria

- *Now* is never written over a time that has not come.
