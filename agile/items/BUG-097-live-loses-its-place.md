# BUG-097: coming back from a channel starts the list again

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Open channel 400 on the television, watch, and press Back. The list is at channel 1 and the remote is on
the tab bar. A catalogue with its categories merged keeps its place and loses the remote the same way.

There is a second half. Walk along the bar afterwards and the next tab takes the remote: it jumps off the
bar into a row of posters that nobody chose.

## Environment

- Platform: TV
- Screen: Live, and Movies or Series with **Merge categories** on
- Symptom: a list back at its start, and a remote that jumps off the bar one tab later

## Root cause

The shell is taken away while something plays, and what a screen wants back has to be saved. Live only
remembered its scroll position. Neither screen remembered which row was opened.

When something closes, the shell leaves a one-time message saying *the viewer is coming back*. The shelves
read it. These two never did, so it was still there for the next tab that does.

## Scope

- Live saves where it was scrolled to.
- Both screens remember the row that was opened and give it the remote.
- Walking to another tab throws the message away.

## Explicit Non-Scope

- Landing on the channel the viewer zapped to. The row is the one that was opened, as on every other screen.

## Acceptance Criteria

- Back from a channel lands on that channel in the list.
- Back from a title in a merged catalogue lands on its poster.
- Walking along the tab bar never moves the remote off it.
