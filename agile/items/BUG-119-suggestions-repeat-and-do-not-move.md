# BUG-119: suggestions repeat a film, and do not move when it is watched again

Found on 2026-12-25 by reading, while writing the same rules for the web app.

## Problem & Motivation

*You may like* offers the same film two or three times when the provider lists it in several qualities. And it is
meant to change when the title behind a suggestion is watched again, which never happened.

## Environment

- Platform: phone and TV
- Precondition: a TMDB key, and enough watched for the row to be there
- Symptom: tiles that repeat; the same row after watching

## Root cause

A chosen film was taken off the list of candidates, and its copies were not. They score the same, so the next
place in the row went to one of them.

A suggestion remembers its cause under the cleaned title, `one piece`. The time it was last watched was kept under
the provider's, `EN | One Piece (1999) 4K`, so looking one up by the other found nothing.

## Scope

- A film is offered once, whatever number of times it is listed.
- What was last watched is kept under the cleaned title.

## Explicit Non-Scope

- How titles are scored.

## Acceptance Criteria

- No film twice in *You may like*.
- Watching a title again replaces the suggestions it caused.
