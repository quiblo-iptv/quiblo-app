# BUG-093: on a television set to Arabic the remote moves the wrong way

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

With the device in Arabic, Hebrew or Persian, the app lays itself out from the right, as the system asks.
Left on the tab bar then goes to the tab on the right, and the highlight sits under a different word from
the one selected. In the player the first and last buttons of a row do not let the remote through to
their neighbours, and the film's timeline fills from the right while Left still means back.

## Environment

- Platform: TV, and the phone's player
- Device language: any written from the right
- Symptom: arrows that go the opposite way, buttons that cannot be reached

## Root cause

Compose mirrors a layout by itself. What was written by hand did not know it had been mirrored:

- keys read as *Left is the previous one*, on the tab bar, the slider's dots and the search field;
- the highlight's place, measured from the left and applied from the right;
- the player's rows, which say that nothing is to the left of the first button;
- the two gradients that darken the side of a picture where the text is.

## Scope

- Hand-read arrow keys go where they point.
- The player's buttons and timeline run from the left in every language, on both apps.
- The highlight and the gradients follow the layout.

## Explicit Non-Scope

- Translating the app. Its words are English in every language, as before.

## Acceptance Criteria

- An arrow moves the highlight in the direction it points, on every screen, in every language.
