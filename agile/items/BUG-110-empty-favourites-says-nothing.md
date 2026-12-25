# BUG-110: Favourites is a blank screen on the phone until something is in it

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Open Favourites on a new phone. Nothing: no title, no picture, no word. The screen has a sentence for this,
*Tap the heart on anything to keep it here*, and it is never shown.

## Environment

- Platform: phone
- Screen: Favourites
- Symptom: an empty screen

## Root cause

The list is handed to the screen whole, as one page. The library that carries pages also carries whether one
is still on its way, and a page handed over whole says nothing about it unless told to. The screen took that
silence for *still loading* and waited, correctly, before calling the list empty.

## Scope

- The list says that it is complete.

## Explicit Non-Scope

- Movies, Series and Live, which are read a page at a time and always said so.

## Acceptance Criteria

- An empty Favourites tells the viewer how to put something in it.
