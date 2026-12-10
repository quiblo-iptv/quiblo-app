# FEAT-042: the phone's "who is watching" looks like the television's

Asked for by the owner on 2026-12-10: "pickup user screen is ugly and its icons, please make it like
the tv design".

## Problem & Motivation

The phone's chooser was a settings form: a list of cards, then — all at once, under them — a row of
eight Material symbols (a star, a paw, a rocket…), a name field and two buttons. The television had
already settled what this screen is: round tiles for everybody, then Add, then Guest, centred under
one question, and faces generated from the name. A household with both saw two apps, and on the
phone their profiles looked like app icons.

## Scope

- **The television's layout.** The question and its line centred; round 80dp tiles — each profile
  with its face, then *Add profile*, then *Guest* with *Nothing is kept when the session ends* —
  wrapping three to a line on a 360dp phone; the hold hint under them.
- **Adding is its own step**, as on the television: the name, *Pick a face* and the twelve faces it
  generates, then *Save* and *Cancel*. The first face is chosen from the start; the faces redraw as
  the name is typed and the chosen position stays chosen. Back returns to the tiles.
- **The same faces.** The seed and the count move to the design system (`offeredFaceSeed`,
  `OFFERED_FACE_COUNT`), and the television uses them, so a name typed on either is offered the same
  twelve.
- **Rename, change face or delete** (a hold on a tile, or Settings → Manage profiles) offers the
  generated faces too, with the face Save will keep shown at the top; nothing is chosen until a face
  is tapped, so a rename keeps the face.
- The eight symbols are no longer offered. A profile that chose one keeps it: `ProfileAvatar` still
  draws every stored key.

## Explicit Non-Scope

- The television's chooser: unchanged.
- Profile data: nothing stored changes shape. A generated face is the `boring:` key it already was.

## Acceptance Criteria

- The phone's chooser shows round tiles — profiles, *Add profile*, *Guest* — under *Who is
  watching?*, as the television does.
- *Add profile* offers twelve generated faces, the same twelve the television offers for that name,
  and the new profile wears the one tapped.
- A hold on a profile opens its editor, whose faces are the same kind.
