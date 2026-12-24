# BUG-074: a new episode stays hidden until the app is restarted

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A viewer opens a series on Monday and again on Tuesday, after a new episode has aired. It is not
there. Refreshing the source does not bring it. On a television nobody closes an app — they press
Home — so it can stay missing for days.

## Environment

- Platform: both; felt on the television
- Source kind: Xtream
- Symptom: an episode the provider has, absent from a series opened earlier

## Root cause

`ChannelRepository` holds a series' details once fetched, for "the session". The comment beside it
reasons that a session is short enough that a relaunch re-reads the truth. Android TV keeps a process
for as long as it has memory for it, and `BUG-069` had already met the same assumption in the launch
sync. A refresh reads the catalogue, in which a series is one row and its episodes are not mentioned.

## Scope

- Held details are believed for half an hour, then asked for again.

## Explicit Non-Scope

- Asking on every opening. Backing out of an episode and into the next one should cost nothing, and
  providers count requests.
- Marking which episode is new.

## Acceptance Criteria

- A series opened twice within minutes costs one request.
- Opened the next day in the same process, it lists what the provider has then.
