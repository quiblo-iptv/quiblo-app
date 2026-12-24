# BUG-082: a year or an accent in a title loses the film

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

*1917* has a poster with nothing written under it. *Blade Runner 2049* is shown as *Blade Runner*, and has
no poster, because the film database was asked for a film of the year 2049. *Amélie* has none either: it
was asked for as *Am lie*. *Retour en force* is shown as *Retour force*.

## Environment

- Platform: both
- Source kind: any
- Symptom: blank or shortened titles on tiles and detail screens; posters and descriptions missing

## Root cause

- **The first year in a title was taken for its release year**, though it may be part of the name.
- **The displayed title lost every year in it**, and every word that is also a marker, with nothing to stop
  it losing all it had.
- **Letters outside ASCII became spaces**, accented ones among them, before the title was asked about.
- **The languages removed from the displayed title were matched in any case**, and *en* is a word.

## Scope

- One rule for the release year, used by the search, the identity and the display: a bracket that opens
  with a year; otherwise the last year written, if some of the title comes before it; never one more than
  a year ahead.
- The displayed title keeps years that are part of the name, and is never blank.
- Accents are removed from the search and the identity, and other Latin letters are kept.
- *AR*, *EN* and *FR* are removed from the displayed title only in capitals.

## Explicit Non-Scope

- *Wonder Woman 1984* with no other year is still read as a film of 1984. Nothing in it says otherwise.

## Acceptance Criteria

- No tile or detail screen has a blank title.
- A film whose name holds a year is found in the film database when the provider also gives its date.
