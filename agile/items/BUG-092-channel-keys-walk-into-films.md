# BUG-092: changing channel from Favourites or Search opens a film

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A viewer opens a channel from Favourites, or from a search, and presses up for the next one. After the
last channel comes a film, playing with no timeline and with nothing kept of where it was left. After
the films comes a series, which does not play at all.

## Environment

- Platform: TV
- Source kind: any
- Symptom: up and down in the player reach things that are not channels

## Root cause

The player moves through the list the channel was chosen from. On Live that list is channels. On
Favourites and Search it holds every kind, and it was handed over whole.

## Scope

- The channels in the list are what up and down move through, in the list's order.

## Explicit Non-Scope

- Reaching channels outside the list. Favourites move through favourites, as before.

## Acceptance Criteria

- Up and down always reach a channel.
