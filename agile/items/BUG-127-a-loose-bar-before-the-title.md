# BUG-127: a title is shown with a loose bar in front of it

Found on 2026-12-25 with a made-up playlist, on the television and in the web app.

## Problem & Motivation

`EN | The Understudy Detectives` was shown as `| The Understudy Detectives`, and `|AR| …` with two bars. Most
playlists write a title in one of these ways, so most tiles, headings and the slider had one.

## Environment

- Platform: phone and TV
- Symptom: as above, on every title with `AR`, `EN` or `FR` in front of a bar, a dash or a colon

## Root cause

`cleanedForDisplay` takes the language and the markers out of a title, and left what parted them from it.
`WEB-DL` lost its *WEB* and kept `-DL` for a neighbouring reason: only `webdl` was on the list in one piece.

## Scope

- A bar, a dash or a colon left at either end of a cleaned title goes too.
- `WEB-DL` goes whole.

## Explicit Non-Scope

- Taking more languages off a title than the three it already did. `DE | Dark` stays as it is written.
- What titles are looked up by and merged by, which has rules of its own.

## Acceptance Criteria

- No tile starts or ends with a mark that parted a tag from it.
- `-30-` and `Mission: Impossible - Fallout` are shown whole.
