# BUG-106: choosing a subtitle while a film is opening sends it to the beginning

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Resume a film at one hour and, while it is still loading, choose one of the provider's subtitles or attach a
file. The film starts from 0:00. Ten seconds later that is what is remembered, and the hour is lost.

## Environment

- Platform: phone and TV
- Screen: player, subtitles menu, while the picture is loading
- Symptom: the film starts over

## Root cause

A subtitle can only be added by opening the film again at the place it is at. That place was asked of the
engine, which answers 0:00 until it has played something.

## Scope

- Until a film has played, its place is the one it was asked to open at. The three ways of changing a
  subtitle use the same answer.

## Explicit Non-Scope

- Adding a subtitle without opening the film again. The engine cannot.

## Acceptance Criteria

- Choosing, attaching or removing a subtitle never moves the film.
