# BUG-100: a film goes back to where it was opened when the system closes the app

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Resume a film at ten minutes on the phone, watch to fifty, answer a call and use other apps for a while.
Android closes Quiblo to free memory, as it does. Come back, and the film starts at ten minutes. Ten
seconds later ten minutes is also what is saved, so the real place is gone for good. After **Start from
beginning** it goes back to the beginning.

## Environment

- Platform: phone
- Screen: player, after the app was closed in the background
- Symptom: the film restarts where this sitting began, and the saved place is overwritten

## Root cause

A screen the system puts back is built from what it was opened with, and the start position is one of those
things. An explicit position beats the saved one, which is right for a press of a button and wrong for a
screen being put back.

## Scope

- A player that is put back starts from the saved place, when there is one.

## Explicit Non-Scope

- The television, which does not put its player back: it opens on Home.

## Acceptance Criteria

- Coming back after the system closed the app carries on from where the viewer was.
- **Resume** and **Start from beginning** do what they say when pressed.
