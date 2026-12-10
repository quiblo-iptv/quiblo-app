# BUG-068: on the phone, some text is drawn one letter to a line

Reported by the owner on 2026-12-10, with two screenshots from a phone in portrait: Settings → App →
Film information, and the player over an episode.

## Problem & Motivation

- **Film information.** *Save and check*, *Turn off* and *Get a key* share one line. The third
  button's label was drawn *G / et / a / ke / y* down the card's right edge.
- **The player.** The episode's title, *Dandadan - Dandadan S01E01*, ran from the top of the screen
  to the bottom a character at a time, and the buttons beside it sat in the middle of the picture.

## Environment

- Platform: phone, portrait
- Version: 0.36.0

## Root cause

Both are a `Row` that is wider than the screen. A row measures its children in order and gives the
last one, or the one that asked for the remaining width, whatever is left. A `Text` given the width
of one or two letters wraps after every one of them, and grows downwards to fit.

- Film information: three buttons, about 365dp of them, in a card about 330dp wide on a 360dp phone.
- The player: Back, the title and five buttons in one bar. Back and the buttons take 288dp, the lock
  keeps 56dp clear, and a portrait phone's 360–410dp leaves the title a letter's width.

## Scope

- Film information: both of its button rows (the key's, and the catalogue fill's) flow onto a second
  line when they do not fit.
- The player: below 448dp of bar (back, five buttons and 160dp of title), the buttons move to a line
  of their own under the title. The title is at most two lines there and one in landscape, with an
  ellipsis. The bar now keeps clear of the lock on whichever side it is parked: moved to the right,
  the lock sat on top of the info button.
- **The others found by searching for the same shape** (rows of buttons or chips that do not wrap):
  Settings → Profile (*Switch profile*, *Manage profiles*), Settings → Backup (*Export*, *Import*),
  Settings → Categories (Live / Movies / Series), and a series' *Merge seasons* / *Newest first*.
  The profile buttons overflow at a large font size (1.3×); the others fit today with little to
  spare, and a longer translation or a larger font would push them over. All now flow.
- The profile chooser's *Add* / *Continue as guest* row is gone with `FEAT-042`.

## Explicit Non-Scope

- The television: its screens are laid out for one width.
- Rows whose text is already bounded (`maxLines` with an ellipsis): a channel row, a category row,
  the bars. They cannot run down the screen.

## Acceptance Criteria

- On a 360dp phone, at the default and at a large font size, every label in Film information and
  Profile reads across on one line.
- In portrait, the player's title reads across, at most two lines, with the buttons beneath it.
- In landscape, one bar, a one-line title.
- With the lock moved to the right, no button sits under it.
