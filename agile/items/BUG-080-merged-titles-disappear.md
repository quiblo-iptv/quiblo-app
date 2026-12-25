# BUG-080: with duplicate titles merged, some titles disappear

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

With *merge duplicate titles* on, a viewer hides the SD category. Every film the provider also lists in
HD and 4K goes with it. A film they favourited in 4K is missing from Favourites. Searching for *4K*
finds nothing at all.

## Environment

- Platform: both
- Source kind: any, with *merge duplicate titles* on
- Symptom: titles missing from categories, Favourites, search and Recently Added

## Root cause

Merging shows one listing of each title, the provider's first. That listing was chosen among all of them,
and the filters were applied to it afterwards. Whatever removed that one row removed the title, though its
other listings passed. The condition is written out in seven queries, and all had it.

## Scope

- The listing shown is the first of those that pass the same query's own filters: hidden categories,
  hidden scripts, the search term, and favourites.
- The counts beside categories follow, so a title is counted where it is shown.
- A hidden category still counts its own titles, so it stays in the screen that shows it again.

## Explicit Non-Scope

- A title is still in one category only, the first that may show it.
- The date in Recently Added. A new listing of a title the source already had is not a new title.
- The heart on a merged tile, which is still that of the listing shown.

## Acceptance Criteria

- No filter removes a title while a listing of it passes that filter.
- The number beside a category is the number of tiles in it.
