# BUG-114: Popular Series is missing for two days after one refused request

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

On a new installation The Movie Database answers for films and refuses for series, because the limit was
reached or the connection dropped between the two. *Popular Movies* is there, *Popular Series* is not, and it
does not come for forty hours.

## Environment

- Platform: phone and TV
- Screen: Home, the popular rows
- Symptom: one of the two rows missing

## Root cause

- Both lists were judged by the older of their two dates. A list that was never fetched has no date, so the
  films' date was the only one, and it was new.
- The background check was written to try again after a refusal. A refusal is given back as an answer and not
  thrown, and the check only looked for something thrown.

## Scope

- Each list has its own age.
- A refusal in the background is tried again, with the system's own waiting between attempts.

## Explicit Non-Scope

- How long a list stands. It is still forty hours.

## Acceptance Criteria

- A list that was refused is asked for again the next time, and one that was answered is not.
