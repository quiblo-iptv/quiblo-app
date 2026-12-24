# BUG-101: a paused film starts playing by itself

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Pause a film, or leave the app with one open. If its connection drops while it waits, the player mends it
and the film plays: out loud, from a pocket or behind another app. Nobody pressed anything, and there is no
player on screen to stop it with.

## Environment

- Platform: phone and TV
- Screen: player, paused or in the background
- Symptom: sound from a film that was paused

## Root cause

Every way the player mends a stream ends in one function that prepares the item again and then says *play*.
The engine already remembers whether it was playing, so that last word was only ever heard by one that was
not.

A paused film keeps filling its buffer, which is why its connection can still drop.

## Scope

- Mending a stream leaves it playing or paused, as it was.
- **Try again** plays, because somebody pressed it.

## Explicit Non-Scope

- Stopping a film's connection in the background, as live does. It keeps its place and its buffer
  (`BUG-037`).

## Acceptance Criteria

- No film makes a sound after being paused until a viewer asks for it.
