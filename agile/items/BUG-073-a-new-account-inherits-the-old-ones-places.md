# BUG-073: a new account inherits the old one's places

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A household changes provider: the old account is removed and a new one added. Films nobody has
opened now say **Resume**, and start in the middle. One shows a subtitle file somebody picked for a
different film. A series opened before the app was restarted lists the old provider's episodes.

## Environment

- Platform: both
- Source kind: Xtream, with a second account added after or beside the first
- Symptom: Resume offered on a title never played; the wrong subtitle; the wrong episodes

## Root cause

A title's stable key is the provider's own number for it — `xtream-vod-42` — and every panel numbers
from one. Favourites and watch events are filed under the source *and* that key. Three tables and two
caches were filed under the key alone:

- `resume_positions`, although the source is a column of it;
- `picked_subtitles`;
- `series_preferences`;
- the session's series and film details in `ChannelRepository`.

With one account the key is enough to tell every title apart, so nothing showed until there were two.

## Scope

- All five are filed under the source and the key.
- Schema 27. Nothing is lost on the way over: a resume point stays with the source it names, and a
  row that names none goes to every source, so what a viewer has today is there after the update.

## Explicit Non-Scope

- **Removing an account and adding the same one again.** It is a new source, and its films start
  from the beginning. Continue Watching and favourites already worked this way; the Resume button on a
  film's own screen did not, and was the only one of the three that carried over. Editing an account
  in place keeps all of it, as before.
- Scores and stand-in posters held in memory while the app is open, which are also filed by key
  alone and can be the old account's until the app is restarted.

## Acceptance Criteria

- Film 42 watched on one account offers Play, not Resume, on another.
- After the update, every resume point, subtitle and series arrangement is still there.
