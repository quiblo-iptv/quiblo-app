# BUG-118: a playlist without dates is all of it new the next day

Found on 2026-12-25 by reading, while writing the same rules for the web app.

## Problem & Motivation

*Recently added* on an M3U playlist is right on the day the playlist is added: the end of the list, under a title
that does not claim dates. From the second launch it claims dates, and shows the start of the list for a month.

On the first day it has a fault of its own: four qualities of the last film are the first four tiles, with
*Merge duplicates* on.

## Environment

- Platform: phone and TV
- Source: any that does not date its titles, which is every M3U playlist
- Symptom: *Recently added* shows the first titles of the playlist, none of them new

## Root cause

The sync at launch dates a title that has no date with the day it runs, so that a title that arrives has one. What
had been there since the first day had no date either, and nothing told the two apart.

The query behind the end of the list never looked at *Merge duplicates*.

## Scope

- Only a title that was not there before is dated.
- Films that could not be read on the first day are a first day of their own when they can.
- Copies of a title are one place at the end of the list.

## Explicit Non-Scope

- Playlists that have been dated already. Nothing tells a wrong date from a right one afterwards. They put
  themselves right as the dates pass thirty days, and a title that arrives in the meantime is in front.

## Acceptance Criteria

- A playlist without dates that has not changed keeps the row of its first day.
- A title that has arrived since is in *Recently added*, with its date.
