# BUG-125: back on Home, the bar has the remote and does not show it

Found on 2026-12-25 on an Android TV 16 emulator, while comparing the web app with this one.

## Problem & Motivation

Pressing Back inside any tab goes to Home, and so does walking the bar to it. The bar had the remote there and drew
itself as if it had not: no ring on *Home*, on a screen where the ring is the only thing that says where a press will
land. It came back after a press or two.

## Environment

- Platform: TV
- Symptom: as above, from every tab and at the first start

## Root cause

Home draws a bar of its own, so going there takes one bar away and puts another on the screen. Android hands the focus
to the new one while the old one is being taken away, before any effect of the new one is running.
`collectIsFocusedAsState` is told of the focus by an event, and nothing was listening for it yet. The same as
`BUG-116`, which put this right for the chips.

## Scope

- The bar reads its focus as a state.

## Explicit Non-Scope

- One bar for every tab. Home's lies over the slider and the others' above the content, on purpose.

## Acceptance Criteria

- The ring is on *Home* whenever Home opens with the remote on the bar.
