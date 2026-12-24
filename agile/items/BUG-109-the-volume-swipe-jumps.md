# BUG-109: swiping for volume jumps back, and the first touch on brightness changes the screen

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Swipe the volume up, turn it down with the phone's keys, and swipe again, only a little: the volume jumps
back up to where the first swipe had left it. In a bed at night, with headphones, that is unpleasant.

In the same way, the first touch on the left half sets the screen to about half, whatever it was. In a dark
room that lights it up.

## Environment

- Platform: phone
- Screen: player, vertical swipes
- Symptom: a jump at the start of a swipe

## Root cause

- The place of the last swipe is kept, because the system only knows whole steps. A function to look again
  when the keys have moved the volume was written with it, and nothing ever called it.
- The brightness said in a comment that it starts from the system's, and started from half.

## Scope

- Both start from where things are.

## Explicit Non-Scope

- Automatic brightness. The system does not tell an app what it is adding to the setting.

## Acceptance Criteria

- A small swipe is a small change, always.
