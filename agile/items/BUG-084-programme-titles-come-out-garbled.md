# BUG-084: some programme titles in the guide are garbled

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

With a provider that sends its guide as plain text, *News* is shown as `5�,` and *Kids* as `*'l`, between
programmes whose names are fine.

## Environment

- Platform: both
- Source kind: Xtream, with a provider that does not encode its guide
- Symptom: short, one-word programme titles shown as symbols

## Root cause

Most panels encode programme titles as base64 and some do not, so the app decodes a title when it can and
keeps it when it cannot. A single word is often valid base64 by accident. The check on the result refused
control characters only, and the conversion to text replaces bytes it cannot read with `�`, which is not
one.

## Scope

- A decoded title is used when it is real UTF-8, and either the original was padded with `=` or two
  characters in three of the result are letters, digits or spaces.

## Explicit Non-Scope

- Judging a whole response at once. Some panels encode some titles and not others.

## Acceptance Criteria

- No plain title is changed, and every encoded one is decoded, in any language.
