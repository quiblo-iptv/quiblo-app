# BUG-123: beside the categories, what is on now is two letters wide

Found on 2026-12-25 on an Android TV 16 emulator, while comparing the web app with this one.

## Problem & Motivation

On Live, each channel shows what is on and how far through it is. With the list of categories on the left, which
is every account with more than one, that is an ellipsis and a bar as short as a hyphen.

## Environment

- Platform: TV
- Precondition: a guide, and more than one category
- Symptom: `…` where the programme's name should be

## Root cause

The channel's name has a width of 320 dp whatever the row has. On a panel 960 dp wide the row beside the
categories has 337 for both.

## Scope

- The name and the programme share the row, 1.3 to 1.
- A channel without a guide gives its name the whole row.

## Explicit Non-Scope

- The categories' width, and the number and logo.

## Acceptance Criteria

- The programme's name can be read beside the categories.
- A long channel name is not cut short where there is no guide.
