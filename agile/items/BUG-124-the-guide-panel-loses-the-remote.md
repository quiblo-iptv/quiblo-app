# BUG-124: a channel's listing loses the remote, and never says what is on now

Found on 2026-12-25 on an Android TV 16 emulator, while comparing the web app with this one.

## Problem & Motivation

Holding OK on a channel opens its listing over the list. Four things were wrong with it:

- *On now* was hardly ever shown beside the channel's name, though it is what the panel opens on.
- Up walked off the panel to whatever is behind it, with the panel still open over it. With no listing the remote
  never got to the panel at all.
- Closing it put the remote on the first category and not on the channel, which had to be found again.
- What dims the list stopped at the list's own edges, which drew a grey box on the screen.

## Environment

- Platform: TV
- Symptom: as above, on every channel

## Root cause

- The header kept the programme the remote was on. The provider's full listing is stored anew a moment after the panel
  opens, every programme under a new id, and the one that was kept was then in no block.
- Nothing kept the focus inside the panel, and nothing in it could hold the focus when it was empty.
- The focus was left to go wherever Compose sends it when what had it is taken away.

## Scope

- The header reads the block the remote is on.
- The panel keeps the focus, and holds it itself when there is no listing.
- Closing it goes back to the channel, as coming back from the player does.
- The dimming covers the screen.

## Explicit Non-Scope

- What a listing shows, and pressing a programme, which still does nothing.

## Acceptance Criteria

- *On now* is there when the panel opens and stays there when the full listing arrives.
- No key but Back leaves the panel.
- Back lands on the channel it was opened from.
