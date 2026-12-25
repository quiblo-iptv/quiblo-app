# BUG-143: the splash has no sound outside Android

Reported by the owner on 2026-12-25, against the desktop program of 0.39.0, and asked for in every version.

## Problem & Motivation

On Android the mark lands on a hit and the camera dives with a whoosh. On a computer the same picture is silent.

## Environment

- Platform: web app on the desktop, in a browser, on LG and Samsung
- Symptom: as above

## Root cause

It was never made. The web app's splash took the picture of `SplashScreen.kt` and not its two clips.

## Scope

- The same two clips at the same two moments, in the web app, and so in everything that is made of it.
- The dive lasts the 700 ms it has on Android, because the second clip lands at the end of it. It was 450 ms.

## Explicit Non-Scope

- A browser that keeps a page silent until it is clicked. There the splash stays silent.
- A setting for it. Android has none.

## Acceptance Criteria

- The desktop program opens with the sound, with nothing clicked before.
- The sound is never in the way of what is played after it.
