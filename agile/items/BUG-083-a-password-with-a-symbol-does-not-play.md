# BUG-083: an account with a symbol in its password lists everything and plays nothing

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

An account whose password has a `#`, `/`, `?`, `%` or a space in it is accepted. Its channels, films and
guide arrive. Every one of them then fails to play.

## Environment

- Platform: both
- Source kind: Xtream
- Symptom: a playback error on everything, with an account that is otherwise fine

## Root cause

The protocol puts the username and password in the path of a stream's URL. `XtreamUrl` joined them in as
they were typed, so a `/` made two parts of one and a `#` ended the address there. The API calls send the
same two as query parameters, which the HTTP client encodes, and that is why everything else worked.

## Scope

- What a path cannot hold is percent-encoded in the username and password of a stream's URL.

## Explicit Non-Scope

- Symbols a path can hold, such as `@`, `!` and `+`. They are sent as before.

## Acceptance Criteria

- Any username and password the panel accepts also play.
