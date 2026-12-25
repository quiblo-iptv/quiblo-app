# BUG-113: Recently Added is short, or empty, when a language is hidden

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Hide a writing system in Settings. If the provider's newest titles are mostly in it, *Recently Added* and
Home's first row show two or three titles, or none, with plenty of new ones behind them.

## Environment

- Platform: phone and TV
- Screen: Home, Recently Added
- Symptom: a short or empty row

## Root cause

The newest forty were read, and the hidden ones taken out of the forty. Every other list in the app hands the
filter to the database, which reads forty that can be shown.

## Scope

- The filter is part of the query, for providers that date their titles and for those that do not.

## Explicit Non-Scope

- The popular and suggested rows. Their titles are chosen before the filter is known, on purpose.

## Acceptance Criteria

- The row is full whenever there are enough new titles to fill it.
