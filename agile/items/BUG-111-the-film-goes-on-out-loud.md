# BUG-111: pull the headphones out and the film goes on out loud

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Watch something on a phone with headphones, on a train or in bed. Pull them out, or let their battery run
down. The film goes on through the speaker. Every other player on the phone pauses.

## Environment

- Platform: phone, and a television with Bluetooth headphones
- Screen: player
- Symptom: sound from the speaker

## Root cause

The system announces that sound is about to come out of the speaker, and the engine pauses on it when it is
built to. It was not.

## Scope

- Losing the headphones pauses.

## Explicit Non-Scope

- Starting again when they are back. The system says nothing about whose they are.

## Acceptance Criteria

- Nothing plays through the speaker after the headphones are gone, until somebody presses Play.
