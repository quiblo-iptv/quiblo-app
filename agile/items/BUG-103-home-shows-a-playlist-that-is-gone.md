# BUG-103: Home's slider shows films of a playlist that was removed, and its heart closes the app

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Remove a playlist and add another. The large slider at the top of Home still shows five titles from the first
one. Pressing the heart on any of them closes the app.

## Environment

- Platform: phone and TV
- Screen: Home (For You), the slider
- Symptom: titles that cannot be played; a crash on the heart

## Root cause

The slider picks its titles once and keeps them. It picks again only when it has none, and removing a
playlist did not take its titles away. The heart then wrote a favourite for a playlist that no longer exists,
which the database refuses.

## Scope

- The slider only shows titles of the playlist on screen. Left with none, it picks again.

## Explicit Non-Scope

- A slider picked by another profile. That goes with everything else a profile leaves behind (`BUG-107`).

## Acceptance Criteria

- No title of a removed playlist is on Home.
