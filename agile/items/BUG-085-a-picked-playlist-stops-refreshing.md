# BUG-085: a playlist picked from the device cannot be refreshed the next day

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A viewer adds a playlist with *Pick a file*. It loads. From the next time the app starts, every refresh
fails, saying the file cannot be read. The file has not moved.

## Environment

- Platform: phone, which has the file picker
- Source kind: M3U, from a file
- Symptom: *that file could not be read* on every refresh after a restart

## Root cause

The system lets an app read a picked document until its process ends. To read it after that, the app has
to ask, and it never did. A comment in `LocalFileContentFetcher` spoke of a persisted permission that
nothing persisted.

## Scope

- The app asks for lasting read access when it first reads the file.

## Explicit Non-Scope

- Playlists picked before this. Their access has ended, and they have to be picked once more.
- Giving the access up when the source is removed. The system does so when the app is uninstalled.

## Acceptance Criteria

- A picked playlist refreshes after the app, and the device, are restarted.
