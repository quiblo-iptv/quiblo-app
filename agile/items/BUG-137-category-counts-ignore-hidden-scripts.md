# BUG-137: The number beside a category counts titles that are hidden

Found on 2026-12-25, reading the queries of the catalogue.

## Problem & Motivation

With a writing system hidden, the phone's list of categories said 48 beside one that opened with twelve titles, and
offered categories that opened with none.

## Environment

- Platform: phone. The television and the web show no numbers.
- Symptom: as above

## Root cause

Every list leaves hidden writing systems out in its query. The query that counts was the one that did not.

## Scope

- Counts and lists leave out the same titles.

## Explicit Non-Scope

- The categories in Settings. A category that was missing there could not be edited, so its number is of everything.

## Acceptance Criteria

- The number beside a category is the number of titles in it.
- A category with nothing to show is not offered.
- Settings still has every category.
