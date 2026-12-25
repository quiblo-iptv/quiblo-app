# BUG-105: a finished film stays in Continue watching, and Resume plays its credits

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Watch a film to the end. It is now the first thing in *Continue watching*, and its page offers *Resume*,
which plays a few seconds of credits and stops. The only way to see it from the start is *Start over*. The
README describes the row as *what you started and have not finished*.

## Environment

- Platform: phone and TV
- Screen: Continue watching on Home, Movies and Series; a film's page
- Symptom: finished films offered again, at their last seconds

## Root cause

Nothing ever asked whether a film was finished. The place it stopped is written down like any other.

## Scope

- A film watched past 95% of its length is finished. It is not in *Continue watching*, and playing it starts
  it over.
- An episode watched past the same point starts over too when it is opened by itself.

## Explicit Non-Scope

- **Series stay in the row**, at the episode they were left on. Finishing an episode is how a viewer comes
  to want the next one, and the row is where they look for it.
- What suggestions are drawn from. A finished film is the best evidence there is, and it is kept.

## Acceptance Criteria

- A finished film is not in *Continue watching*, and one left halfway is.
- *Play* on a finished film plays it from the beginning.
