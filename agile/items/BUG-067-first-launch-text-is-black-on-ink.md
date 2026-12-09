# BUG-067: the first-launch screens on the phone are black text on ink

Reported by the owner on 2026-12-09, on first launch of a local release build of 0.35.0, which
was never published.

## Problem & Motivation

A fresh install opened on an empty dark page with only a *Next* button. The consent screens'
title and body were there, drawn black on the ink background. Somebody who cannot read what the app
is cannot be said to have agreed to anything (`FREEZE.md` Amendment 9).

## Environment

- Platform: phone
- Version: 0.35.0
- Symptom: first launch, before any profile exists

## Root cause

- **No surface under the gates.** `ConsentGate` and `ProfileGate` draw bare columns in front of the
  app, outside its `Scaffold`. Text there takes the default content colour, black. On the old
  light scheme that was legible by accident; 0.35.0 made the phone ink and it vanished. The button
  kept its own colours, so it was the only thing left.
- **No insets.** The app is edge to edge, and the gates did not pad for the status bar.

## Scope

- One `Surface` in the background colour under both gates and the app, in `MainActivity`, so the
  content colour is `onBackground` everywhere below it.
- `safeDrawingPadding` on the consent screens and the profile chooser.

## Explicit Non-Scope

- The television's consent and profile screens: they have their own surfaces.
- The wording of the screens.

## Acceptance Criteria

- On the dark and the light scheme, both consent screens and the profile chooser show their text in
  the scheme's foreground colour, clear of the status bar.
