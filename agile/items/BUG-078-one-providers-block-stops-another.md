# BUG-078: one provider's block stops every other

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A provider starts refusing a household's requests. They add a second one to get away from it, and the app
says the *second* provider is refusing them, without having asked it. It says so for fifteen minutes,
and again each time the first is refreshed, which happens on every launch.

## Environment

- Platform: both
- Source kind: Xtream, two sources or more
- Symptom: *Your provider is temporarily refusing requests* for a provider that is not

## Root cause

When a panel refuses the app, `XtreamSource` stops asking for fifteen minutes and remembers that across
a restart, because every request during a block makes it longer. One `XtreamSource` serves every Xtream
source, and it held one deadline. `GuideRepository` has a second gate of its own, with the same fault.

## Scope

- One deadline for each panel, in memory and on disk, named by its base URL.
- Two accounts on one panel share it. A panel refuses an address, not an account.
- The guide's own gate is kept for each source.

## Explicit Non-Scope

- How long the app waits, and what counts as a refusal.

## Acceptance Criteria

- With one provider refusing, another can be added, refreshed and browsed.
- The one refusing is still left alone for fifteen minutes, across a restart too.
