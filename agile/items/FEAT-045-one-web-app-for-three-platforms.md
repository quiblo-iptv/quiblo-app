# FEAT-045: one web app that looks like the television app

Asked for by the owner on 2026-12-24: full support for LG and Samsung, with the same screens and the same everything.
First as an ordinary web app that is driven as if by a remote, then as the two televisions' apps, and for a computer
as a Tauri program, so that nobody has to host it.

## Problem & Motivation

Most televisions sold are Samsungs and LGs. Neither runs Android and both run web apps.

## Scope

- Every screen of the television app: the first run, profiles, Home, Live with the guide, Movies, Series, Search,
  Favourites, a film, a series, the player with its menus, Settings, playlists and accounts.
- The same rules underneath: M3U and Xtream, titles and their copies, the guide, history, suggestions, *The Movie
  Database*.
- Four arrows, OK and Back, and nothing else needed. A mouse works too.
- The words of the Android app, copied out of it and not written again.

## Explicit Non-Scope

- A website. It runs in a browser for whoever works on it, and it is shipped as FEAT-047, FEAT-048 and FEAT-049.
- Backup files, a playlist from a file, a subtitle from a file: neither television has a file picker.
- Matching the screen to a film's frame rate, channel pictures from outside the playlist, the scan of the whole
  catalogue, the light theme, and the log of failures.

## Acceptance Criteria

- AC-WEB-01 to AC-WEB-06.
