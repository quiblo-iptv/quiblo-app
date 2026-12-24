# BUG-075: only one quality of a channel gets its new address

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A playlist lists a channel in HD, FHD and 4K under one guide id, and its addresses carry a token that
expires. The launch sync renews one of the three. The other two keep yesterday's address and do not
play. If the provider adds a fourth quality, it takes the place of one of the three.

## Environment

- Platform: both
- Source kind: any; worst on an M3U playlist with expiring addresses
- Trigger: the merge that runs on every launch since `0.36.2`. The refresh button repairs it.
- Symptom: some qualities of a channel dead, or one of them missing

## Root cause

A guide id is a channel's identity here, and providers give all of its qualities the same one.
`replaceForSource`, behind the refresh button, stores every listing. `mergeForSource` looked rows up by
identity in a map that holds one row for each, and wrote only the last listing to it. The other stored
rows were neither written nor removed.

The merge's comment and a test described this folding as intended, and it is, for a catalogue that
only ever merges. No catalogue does: the first load and every pressed refresh store them all.

## Scope

- The first listing of a key takes the first stored row of it, the second takes the second. A listing
  with no stored row is added; a stored row with no listing is removed.
- **The test that asserted the folding now asserts the opposite.** The two ways of refreshing give the
  same list.

## Explicit Non-Scope

- One favourite covers all the qualities of a channel, as before. They share an identity.
- Drawing them once. That is the *merge duplicate titles* setting.

## Acceptance Criteria

- After a launch, every quality plays, and there are as many as the provider lists.
- A launch with nothing new still writes nothing.
