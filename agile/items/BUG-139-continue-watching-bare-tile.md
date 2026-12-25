# BUG-139: *Continue watching* has the raw name and, without artwork, no tile

Found on 2026-12-25, trying the update from 0.37.0 on an emulator.

## Problem & Motivation

A film called *Midnight at Pump Nine* on every other screen was *Midnight at Pump Nine [SD] 2003* in *Continue
watching*. On the television there was also nothing above the name but a progress bar in the air.

## Environment

- Platform: name: television and phone. Tile: television.
- Symptom: as above

## Root cause

- The row wrote the title as the provider sends it. Every other row cleans it.
- The placeholder was drawn only for a film without an address for its artwork. An address that answers with nothing,
  which is common, left the place empty. The phone already handled both.

## Scope

- The name as on the other rows, and the placeholder while artwork loads and when it does not.

## Explicit Non-Scope

- The name in the player, which is the provider's own.

## Acceptance Criteria

- One name for one film on all rows.
- A tile is never without a surface.
